package com.laptopstore.order.service;

import com.laptopstore.common.exception.AppException;
import com.laptopstore.order.dto.OrderResponse;
import com.laptopstore.order.entity.Order;
import com.laptopstore.order.entity.OrderItem;
import com.laptopstore.order.entity.OrderStatus;
import com.laptopstore.order.entity.OrderStatusHistory;
import com.laptopstore.order.entity.PaymentMethod;
import com.laptopstore.order.entity.PaymentStatus;
import com.laptopstore.order.exception.OrderErrorCode;
import com.laptopstore.payment.exception.PaymentErrorCode;
import com.laptopstore.order.port.CreateOrderCommand;
import com.laptopstore.order.port.OrderClock;
import com.laptopstore.order.repository.OrderItemRepository;
import com.laptopstore.order.repository.OrderRepository;
import com.laptopstore.order.repository.OrderStatusHistoryRepository;
import com.laptopstore.user.api.UserAccountApi;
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
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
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
    private final UserAccountApi userAccountApi;
    private final OrderClock orderClock;
    private final OrderResponseAssembler assembler;

    public OrderCreationService(
        OrderRepository orderRepository,
        OrderItemRepository orderItemRepository,
        OrderStatusHistoryRepository historyRepository,
        UserAccountApi userAccountApi,
        OrderClock orderClock,
        OrderResponseAssembler assembler
    ) {
        this.orderRepository = orderRepository;
        this.orderItemRepository = orderItemRepository;
        this.historyRepository = historyRepository;
        this.userAccountApi = userAccountApi;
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

    /**
     * Khóa bản ghi {@code users} của người mua (FOR UPDATE + kiểm tra còn hoạt động) và kiểm tra lại
     * {@code (userId, requestKey)} trong cùng giao dịch checkout.
     * TV2 phải gọi bước này ở đầu giao dịch đặt hàng, TRƯỚC khi áp voucher hoặc giữ kho,
     * để hai request checkout đồng thời cùng {@code requestKey} được tuần tự hóa và cùng trả về một {@code orderId}.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<OrderResponse> lockBuyerAndFindExistingOrder(Long userId, UUID requestKey) {
        if (userId == null || requestKey == null) {
            throw new AppException(OrderErrorCode.INVALID_ORDER_REQUEST);
        }
        lockActiveBuyerOrThrow(userId);
        return orderRepository.findByUserIdAndRequestKey(userId, requestKey)
            .map(assembler::toResponse);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public OrderResponse createOrder(CreateOrderCommand command) {
        if (command == null || command.userId() == null || command.requestKey() == null) {
            throw new AppException(OrderErrorCode.INVALID_ORDER_REQUEST);
        }

        // Khóa bản ghi users trước khi kiểm tra (userId, requestKey) để tuần tự hóa request đồng thời cùng key.
        // Nếu TV2 đã gọi lockBuyerAndFindExistingOrder() trong cùng giao dịch, khóa FOR UPDATE tự tái nhập an toàn.
        lockActiveBuyerOrThrow(command.userId());

        // Idempotent: gửi lặp hoặc gửi đồng thời cùng (userId, requestKey) trả đơn đã tạo, không tạo đơn thứ hai.
        Optional<Order> existing = orderRepository.findByUserIdAndRequestKey(command.userId(), command.requestKey());
        if (existing.isPresent()) {
            return assembler.toResponse(existing.get());
        }

        String recipient = requireNonBlank(command.recipient(), OrderErrorCode.INVALID_ORDER_REQUEST, "recipient", "Thiếu tên người nhận.");
        String phone = requireNonBlank(command.phone(), OrderErrorCode.INVALID_ORDER_REQUEST, "phone", "Thiếu số điện thoại người nhận.");
        if (phone.length() > 20) {
            throw OrderErrorCode.INVALID_ORDER_REQUEST.forField("phone", "Số điện thoại tối đa 20 ký tự.");
        }
        String shippingAddress = requireNonBlank(command.shippingAddress(), OrderErrorCode.INVALID_ORDER_REQUEST, "shippingAddress", "Thiếu địa chỉ giao hàng.");

        if (command.paymentMethod() == null) {
            throw OrderErrorCode.INVALID_ORDER_REQUEST.forField("paymentMethod", "Thiếu phương thức thanh toán.");
        }
        if (command.items() == null || command.items().isEmpty()) {
            throw new AppException(OrderErrorCode.EMPTY_ORDER_ITEMS);
        }
        if (command.shippingFee() < 0) {
            throw OrderErrorCode.INVALID_ORDER_REQUEST.forField("shippingFee", "Phí vận chuyển không được âm.");
        }
        if(command.delivery()!=null){
            var delivery=command.delivery();
            if(delivery.quoteId()==null||delivery.method()==null||delivery.fee()!=command.shippingFee()||!shippingAddress.equals(delivery.destinationAddress())
                ||delivery.originAddress()==null||delivery.originAddress().isBlank()||delivery.etaLabel()==null||delivery.policyVersion()==null)
                throw new AppException(OrderErrorCode.INVALID_ORDER_REQUEST);
            boolean validHome="GOOGLE".equals(delivery.provider())?delivery.distanceMeters()==null
                :"FIXTURE".equals(delivery.provider())&&delivery.distanceMeters()!=null&&delivery.distanceMeters()>=0;
            if(delivery.method()==com.laptopstore.order.port.DeliverySnapshot.Method.PICKUP
                ? delivery.fee()!=0||delivery.distanceMeters()!=null||!"STORE".equals(delivery.provider())||!delivery.originAddress().equals(delivery.destinationAddress())
                : !validHome)
                throw new AppException(OrderErrorCode.INVALID_ORDER_REQUEST);
        }

        long subtotal = 0L;
        Set<Long> seenVariantIds = new HashSet<>();
        for (CreateOrderCommand.ItemSnapshot item : command.items()) {
            if (item == null || item.variantId() == null) {
                throw new AppException(OrderErrorCode.INVALID_ORDER_ITEM);
            }
            if (!seenVariantIds.add(item.variantId())) {
                throw new AppException(OrderErrorCode.DUPLICATE_ORDER_SKU);
            }
            requireNonBlank(item.productName(), OrderErrorCode.INVALID_ORDER_ITEM, "productName", "Thiếu tên sản phẩm chụp trên dòng đơn.");
            requireNonBlank(item.sku(), OrderErrorCode.INVALID_ORDER_ITEM, "sku", "Thiếu mã SKU trên dòng đơn.");
            requireNonBlank(item.configuration(), OrderErrorCode.INVALID_ORDER_ITEM, "configuration", "Thiếu mô tả cấu hình trên dòng đơn.");
            if (item.unitPrice() <= 0 || item.quantity() <= 0 || item.warrantyMonths() <= 0) {
                throw new AppException(OrderErrorCode.INVALID_ORDER_ITEM);
            }
            try {
                long lineTotal = Math.multiplyExact(item.unitPrice(), item.quantity());
                subtotal = Math.addExact(subtotal, lineTotal);
            } catch (ArithmeticException ex) {
                throw new AppException(OrderErrorCode.INVALID_ORDER_ITEM, ex);
            }
        }

        String voucherCode = cleanOptional(command.voucherCode());
        if (command.voucherId() == null) {
            if (voucherCode != null || command.discount() != 0L) {
                throw new AppException(OrderErrorCode.INVALID_VOUCHER_SNAPSHOT);
            }
        } else {
            if (voucherCode == null || command.discount() <= 0L || command.discount() >= subtotal) {
                throw new AppException(OrderErrorCode.INVALID_VOUCHER_SNAPSHOT);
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
                throw new AppException(PaymentErrorCode.QR_OUTSIDE_HOURS);
            }
            String rawTransfer = requireNonBlank(command.transferCode(), OrderErrorCode.INVALID_QR_TERMS, "transferCode", "Thiếu mã nội dung chuyển khoản QR.");
            transferCode = rawTransfer.toUpperCase(Locale.ROOT);
            if (!TRANSFER_CODE_PATTERN.matcher(transferCode).matches()) {
                throw OrderErrorCode.INVALID_QR_TERMS.forField("transferCode", "Mã nội dung chuyển khoản chỉ được chứa chữ hoa và số.");
            }
            Instant expectedPayBy = createdAt.plus(QR_PAY_WINDOW);
            Instant expectedHoldUntil = createdAt.plus(QR_HOLD_WINDOW);
            payBy = command.payBy() != null ? command.payBy().truncatedTo(ChronoUnit.MICROS) : expectedPayBy;
            holdUntil = command.holdUntil() != null ? command.holdUntil().truncatedTo(ChronoUnit.MICROS) : expectedHoldUntil;
            if (!payBy.equals(expectedPayBy) || !holdUntil.equals(expectedHoldUntil)) {
                throw new AppException(OrderErrorCode.INVALID_QR_TERMS);
            }
        } else {
            if (cleanOptional(command.transferCode()) != null || command.payBy() != null || command.holdUntil() != null) {
                throw new AppException(OrderErrorCode.INVALID_COD_TERMS);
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
        order.setDelivery(command.delivery());
        order.setTransferCode(transferCode);
        order.setPayBy(payBy);
        order.setHoldUntil(holdUntil);

        Order savedOrder;
        try {
            savedOrder = orderRepository.saveAndFlush(order);
        } catch (DataIntegrityViolationException failure) {
            if (failure.getCause() instanceof ConstraintViolationException violation && "23505".equals(violation.getSQLState())) {
                String constraint = violation.getConstraintName();
                if ("one_pending_qr".equals(constraint)) {
                    throw new AppException(PaymentErrorCode.PENDING_QR_EXISTS, failure);
                }
                if ("orders_order_code_key".equals(constraint)) {
                    throw new AppException(OrderErrorCode.ORDER_CODE_EXISTS, failure);
                }
                if ("orders_transfer_code_key".equals(constraint)) {
                    throw new AppException(PaymentErrorCode.TRANSFER_CODE_CONFLICT, failure);
                }
            }
            throw failure;
        }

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
                throw OrderErrorCode.INVALID_ORDER_CODE.forField("orderCode", "Mã đơn hàng tối đa 40 ký tự.");
            }
            if (orderRepository.existsByOrderCode(normalized)) {
                throw new AppException(OrderErrorCode.ORDER_CODE_EXISTS);
            }
            return normalized;
        }
        for (int attempt = 0; attempt < 5; attempt++) {
            String candidate = "DH" + UUID.randomUUID().toString().replace("-", "").substring(0, 10).toUpperCase(Locale.ROOT);
            if (!orderRepository.existsByOrderCode(candidate)) {
                return candidate;
            }
        }
        throw new AppException(OrderErrorCode.ORDER_CODE_GENERATION_FAILED);
    }

    private void lockActiveBuyerOrThrow(Long userId) {
        userAccountApi.lockForSession(userId)
            .orElseThrow(() -> new AppException(OrderErrorCode.BUYER_ACCOUNT_UNAVAILABLE));
    }

    private static String requireNonBlank(String raw, OrderErrorCode errorCode, String field, String detail) {
        String cleaned = cleanOptional(raw);
        if (cleaned == null) {
            throw errorCode.forField(field, detail);
        }
        return cleaned;
    }

    private static String cleanOptional(String raw) {
        return (raw == null || raw.isBlank()) ? null : raw.trim();
    }
}
