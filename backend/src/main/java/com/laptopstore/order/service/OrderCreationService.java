package com.laptopstore.order.service;

import com.laptopstore.common.AppException;
import com.laptopstore.order.dto.OrderResponse;
import com.laptopstore.order.entity.Order;
import com.laptopstore.order.entity.OrderItem;
import com.laptopstore.order.entity.OrderStatus;
import com.laptopstore.order.entity.OrderStatusHistory;
import com.laptopstore.order.entity.PaymentMethod;
import com.laptopstore.order.entity.PaymentStatus;
import com.laptopstore.order.port.CreateOrderCommand;
import com.laptopstore.order.port.OrderClock;
import com.laptopstore.order.repository.OrderItemRepository;
import com.laptopstore.order.repository.OrderRepository;
import com.laptopstore.order.repository.OrderStatusHistoryRepository;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Dịch vụ tạo đơn hàng và lưu bản sao giá, cấu hình, thời hạn bảo hành cùng lịch sử trạng thái ban đầu.
 * TV2 (checkout) gọi dịch vụ này trong cùng giao dịch sau khi đã tính lại giá, kiểm voucher,
 * kiểm kho (với QR) và lấy điều khoản phiên QR từ TV4.
 */
@Service
public class OrderCreationService {

    private static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final LocalTime QR_OPEN_TIME = LocalTime.of(8, 0);
    private static final LocalTime QR_CLOSE_TIME = LocalTime.of(20, 30);
    private static final Duration QR_PAY_WINDOW = Duration.ofMinutes(15);
    private static final Duration QR_HOLD_WINDOW = Duration.ofMinutes(30);
    private static final Pattern TRANSFER_CODE_PATTERN = Pattern.compile("^[A-Z0-9]{1,32}$");

    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final OrderStatusHistoryRepository historyRepository;
    private final OrderClock orderClock;
    private final OrderResponseAssembler assembler;

    public OrderCreationService(
        OrderRepository orderRepository,
        OrderItemRepository orderItemRepository,
        OrderStatusHistoryRepository historyRepository,
        OrderClock orderClock,
        OrderResponseAssembler assembler
    ) {
        this.orderRepository = orderRepository;
        this.orderItemRepository = orderItemRepository;
        this.historyRepository = historyRepository;
        this.orderClock = orderClock;
        this.assembler = assembler;
    }

    @Transactional(readOnly = true)
    public Optional<OrderResponse> findByUserAndRequestKey(Long userId, UUID requestKey) {
        if (userId == null || requestKey == null) {
            return Optional.empty();
        }
        return orderRepository.findByUserIdAndRequestKey(userId, requestKey)
            .map(assembler::toResponse);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public OrderResponse createOrder(CreateOrderCommand command) {
        if (command == null || command.userId() == null || command.requestKey() == null) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_ORDER_REQUEST", "Thiếu thông tin người mua hoặc requestKey.");
        }

        // Idempotent: gửi lặp cùng (userId, requestKey) trả đơn cũ, không tạo đơn thứ hai.
        Optional<Order> existing = orderRepository.findByUserIdAndRequestKey(command.userId(), command.requestKey());
        if (existing.isPresent()) {
            return assembler.toResponse(existing.get());
        }

        String recipient = requireNonBlank(command.recipient(), "INVALID_ORDER_REQUEST", "Thiếu tên người nhận.");
        String phone = requireNonBlank(command.phone(), "INVALID_ORDER_REQUEST", "Thiếu số điện thoại người nhận.");
        if (phone.length() > 20) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_ORDER_REQUEST", "Số điện thoại tối đa 20 ký tự.");
        }
        String shippingAddress = requireNonBlank(command.shippingAddress(), "INVALID_ORDER_REQUEST", "Thiếu địa chỉ giao hàng.");

        if (command.paymentMethod() == null) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_ORDER_REQUEST", "Thiếu phương thức thanh toán.");
        }
        if (command.items() == null || command.items().isEmpty()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "EMPTY_ORDER_ITEMS", "Đơn hàng phải có ít nhất một dòng sản phẩm.");
        }
        if (command.shippingFee() < 0) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_ORDER_REQUEST", "Phí vận chuyển không được âm.");
        }

        long subtotal = 0L;
        Set<Long> seenVariantIds = new HashSet<>();
        for (CreateOrderCommand.ItemSnapshot item : command.items()) {
            if (item == null || item.variantId() == null) {
                throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_ORDER_ITEM", "Dòng sản phẩm không hợp lệ.");
            }
            if (!seenVariantIds.add(item.variantId())) {
                throw new AppException(HttpStatus.BAD_REQUEST, "DUPLICATE_ORDER_SKU", "Mỗi SKU chỉ được xuất hiện một lần trong cùng đơn hàng.");
            }
            requireNonBlank(item.productName(), "INVALID_ORDER_ITEM", "Thiếu tên sản phẩm chụp trên dòng đơn.");
            requireNonBlank(item.sku(), "INVALID_ORDER_ITEM", "Thiếu mã SKU trên dòng đơn.");
            requireNonBlank(item.configuration(), "INVALID_ORDER_ITEM", "Thiếu mô tả cấu hình trên dòng đơn.");
            if (item.unitPrice() <= 0 || item.quantity() <= 0 || item.warrantyMonths() <= 0) {
                throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_ORDER_ITEM", "Đơn giá, số lượng và số tháng bảo hành phải lớn hơn 0.");
            }
            try {
                long lineTotal = Math.multiplyExact(item.unitPrice(), item.quantity());
                subtotal = Math.addExact(subtotal, lineTotal);
            } catch (ArithmeticException ex) {
                throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_ORDER_ITEM", "Giá trị dòng đơn vượt quá giới hạn cho phép.");
            }
        }

        String voucherCode = cleanOptional(command.voucherCode());
        if (command.voucherId() == null) {
            if (voucherCode != null || command.discount() != 0L) {
                throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_VOUCHER_SNAPSHOT", "Thông tin voucher không nhất quán.");
            }
        } else {
            if (voucherCode == null || command.discount() <= 0L || command.discount() >= subtotal) {
                throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_VOUCHER_SNAPSHOT", "Mức giảm voucher phải lớn hơn 0 và nhỏ hơn tiền hàng.");
            }
        }

        Instant createdAt = (command.createdAt() != null ? command.createdAt() : orderClock.now())
            .truncatedTo(ChronoUnit.MICROS);
        String transferCode = null;
        Instant payBy = null;
        Instant holdUntil = null;

        if (command.paymentMethod() == PaymentMethod.QR) {
            LocalTime vnTime = createdAt.atZone(VN_ZONE).toLocalTime();
            if (vnTime.isBefore(QR_OPEN_TIME) || !vnTime.isBefore(QR_CLOSE_TIME)) {
                throw new AppException(
                    HttpStatus.BAD_REQUEST,
                    "QR_OUTSIDE_HOURS",
                    "Cửa hàng nhận đơn chuyển khoản từ 08:00 đến trước 20:30 giờ Việt Nam."
                );
            }
            String rawTransfer = requireNonBlank(command.transferCode(), "INVALID_QR_TERMS", "Thiếu mã nội dung chuyển khoản QR.");
            transferCode = rawTransfer.toUpperCase(Locale.ROOT);
            if (!TRANSFER_CODE_PATTERN.matcher(transferCode).matches()) {
                throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_QR_TERMS", "Mã nội dung chuyển khoản chỉ được chứa chữ hoa và số.");
            }
            Instant expectedPayBy = createdAt.plus(QR_PAY_WINDOW);
            Instant expectedHoldUntil = createdAt.plus(QR_HOLD_WINDOW);
            payBy = command.payBy() != null ? command.payBy().truncatedTo(ChronoUnit.MICROS) : expectedPayBy;
            holdUntil = command.holdUntil() != null ? command.holdUntil().truncatedTo(ChronoUnit.MICROS) : expectedHoldUntil;
            if (!payBy.equals(expectedPayBy) || !holdUntil.equals(expectedHoldUntil)) {
                throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_QR_TERMS", "Hạn chuyển QR phải đúng +15 phút và hạn giữ phải đúng +30 phút từ lúc tạo đơn.");
            }
        } else {
            if (cleanOptional(command.transferCode()) != null || command.payBy() != null || command.holdUntil() != null) {
                throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_COD_TERMS", "Đơn COD không có mã chuyển khoản hoặc hạn giữ QR.");
            }
        }

        String orderCode = resolveOrderCode(command.orderCode());

        Order order = new Order();
        order.setOrderCode(orderCode);
        order.setUserId(command.userId());
        order.setRequestKey(command.requestKey());
        order.setCreatedAt(createdAt);
        order.setRecipient(recipient);
        order.setPhone(phone);
        order.setShippingAddress(shippingAddress);
        order.setStatus(OrderStatus.PENDING);
        order.setPaymentMethod(command.paymentMethod());
        order.setPaymentStatus(PaymentStatus.UNPAID);
        order.setVoucherId(command.voucherId());
        order.setVoucherCode(voucherCode);
        order.setSubtotal(subtotal);
        order.setDiscount(command.discount());
        order.setShippingFee(command.shippingFee());
        order.setTransferCode(transferCode);
        order.setPayBy(payBy);
        order.setHoldUntil(holdUntil);

        Order savedOrder = orderRepository.saveAndFlush(order);

        List<OrderItem> itemEntities = new ArrayList<>(command.items().size());
        for (CreateOrderCommand.ItemSnapshot snap : command.items()) {
            OrderItem item = new OrderItem();
            item.setOrderId(savedOrder.getId());
            item.setVariantId(snap.variantId());
            item.setProductName(snap.productName().trim());
            item.setSku(snap.sku().trim().toUpperCase(Locale.ROOT));
            item.setConfiguration(snap.configuration().trim());
            item.setWarrantyMonths(snap.warrantyMonths());
            item.setUnitPrice(snap.unitPrice());
            item.setQuantity(snap.quantity());
            itemEntities.add(item);
        }
        orderItemRepository.saveAllAndFlush(itemEntities);

        String initReason = command.paymentMethod() == PaymentMethod.QR
            ? "Tạo đơn QR (mã " + transferCode + "), giữ tạm đủ hàng trong 30 phút."
            : "Đã nhận đơn COD. Cửa hàng sẽ kiểm tra và xác nhận còn hàng.";
        historyRepository.saveAndFlush(new OrderStatusHistory(
            savedOrder.getId(),
            OrderStatus.PENDING,
            command.userId(),
            initReason,
            createdAt
        ));

        return assembler.toResponse(savedOrder);
    }

    private String resolveOrderCode(String supplied) {
        String cleaned = cleanOptional(supplied);
        if (cleaned != null) {
            String normalized = cleaned.toUpperCase(Locale.ROOT);
            if (normalized.length() > 40) {
                throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_ORDER_CODE", "Mã đơn hàng tối đa 40 ký tự.");
            }
            if (orderRepository.existsByOrderCode(normalized)) {
                throw new AppException(HttpStatus.CONFLICT, "ORDER_CODE_EXISTS", "Mã đơn hàng đã tồn tại.");
            }
            return normalized;
        }
        for (int attempt = 0; attempt < 5; attempt++) {
            String candidate = "DH" + UUID.randomUUID().toString().replace("-", "").substring(0, 10).toUpperCase(Locale.ROOT);
            if (!orderRepository.existsByOrderCode(candidate)) {
                return candidate;
            }
        }
        throw new AppException(HttpStatus.CONFLICT, "ORDER_CODE_GENERATION_FAILED", "Không thể sinh mã đơn hàng duy nhất.");
    }

    private static String requireNonBlank(String raw, String code, String message) {
        String cleaned = cleanOptional(raw);
        if (cleaned == null) {
            throw new AppException(HttpStatus.BAD_REQUEST, code, message);
        }
        return cleaned;
    }

    private static String cleanOptional(String raw) {
        return (raw == null || raw.isBlank()) ? null : raw.trim();
    }
}
