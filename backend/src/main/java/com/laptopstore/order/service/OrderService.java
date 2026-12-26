package com.laptopstore.order.service;

import com.laptopstore.common.AppException;
import com.laptopstore.order.dto.CompleteReturnLineRequest;
import com.laptopstore.order.dto.OrderResponse;
import com.laptopstore.order.entity.Order;
import com.laptopstore.order.entity.OrderItem;
import com.laptopstore.order.entity.OrderStatus;
import com.laptopstore.order.entity.OrderStatusHistory;
import com.laptopstore.order.entity.PaymentMethod;
import com.laptopstore.order.entity.PaymentStatus;
import com.laptopstore.order.port.OrderClock;
import com.laptopstore.order.port.OrderInventoryPort;
import com.laptopstore.order.port.OrderRefundPort;
import com.laptopstore.order.port.ReturnStockLineCommand;
import com.laptopstore.order.repository.OrderActor;
import com.laptopstore.order.repository.OrderItemRepository;
import com.laptopstore.order.repository.OrderReadRepository;
import com.laptopstore.order.repository.OrderRepository;
import com.laptopstore.order.repository.OrderStatusHistoryRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderService {

    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final OrderStatusHistoryRepository historyRepository;
    private final OrderReadRepository orderReadRepository;
    private final OrderInventoryPort inventoryPort;
    private final OrderRefundPort refundPort;
    private final OrderClock orderClock;
    private final OrderResponseAssembler assembler;

    public OrderService(
        OrderRepository orderRepository,
        OrderItemRepository orderItemRepository,
        OrderStatusHistoryRepository historyRepository,
        OrderReadRepository orderReadRepository,
        OrderInventoryPort inventoryPort,
        OrderRefundPort refundPort,
        OrderClock orderClock,
        OrderResponseAssembler assembler
    ) {
        this.orderRepository = orderRepository;
        this.orderItemRepository = orderItemRepository;
        this.historyRepository = historyRepository;
        this.orderReadRepository = orderReadRepository;
        this.inventoryPort = inventoryPort;
        this.refundPort = refundPort;
        this.orderClock = orderClock;
        this.assembler = assembler;
    }

    @Transactional(readOnly = true)
    public List<OrderResponse> listMyOrders(OrderActor actor, OrderStatus statusFilter) {
        List<Order> orders = statusFilter == null
            ? orderRepository.findByUserIdOrderByCreatedAtDescIdDesc(actor.id())
            : orderRepository.findByUserIdAndStatusOrderByCreatedAtDescIdDesc(actor.id(), statusFilter);
        return assembler.toResponses(orders);
    }

    @Transactional(readOnly = true)
    public OrderResponse getOrderDetail(Long orderId, OrderActor actor) {
        Order order = orderRepository.findById(orderId)
            .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Không tìm thấy đơn hàng."));
        if (!actor.isAdmin() && !order.getUserId().equals(actor.id())) {
            throw new AppException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Bạn không có quyền truy cập đơn hàng này.");
        }
        return assembler.toResponse(order);
    }

    @Transactional(readOnly = true)
    public List<OrderResponse> listAdminOrders(OrderStatus statusFilter, PaymentMethod paymentMethodFilter, String keyword) {
        List<Long> orderedIds = orderReadRepository.listAdminOrderIds(statusFilter, paymentMethodFilter, keyword);
        if (orderedIds.isEmpty()) {
            return List.of();
        }
        Map<Long, Order> byId = orderRepository.findByIdIn(orderedIds).stream()
            .collect(Collectors.toMap(Order::getId, o -> o));
        List<Order> sorted = new ArrayList<>(orderedIds.size());
        for (Long id : orderedIds) {
            Order found = byId.get(id);
            if (found != null) {
                sorted.add(found);
            }
        }
        return assembler.toResponses(sorted);
    }

    @Transactional(readOnly = true)
    public OrderResponse getAdminOrderDetail(Long orderId) {
        Order order = orderRepository.findById(orderId)
            .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Không tìm thấy đơn hàng."));
        return assembler.toResponse(order);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public OrderResponse confirmCodOrder(Long orderId, OrderActor admin) {
        Order order = lockOrderOrThrow(orderId);
        if (order.getPaymentMethod() != PaymentMethod.COD) {
            throw new AppException(
                HttpStatus.BAD_REQUEST,
                "INVALID_TRANSITION",
                "Đơn chuyển khoản QR phải được xác nhận thông qua bước đối chiếu giao dịch ngân hàng."
            );
        }
        if (order.getStatus() != OrderStatus.PENDING) {
            throw new AppException(
                HttpStatus.CONFLICT,
                "INVALID_TRANSITION",
                "Chỉ được xác nhận đơn COD đang ở trạng thái Chờ xác nhận."
            );
        }

        List<OrderItem> items = requireOrderItems(orderId);
        Map<Long, Integer> variantQtyMap = toVariantQuantityMap(items);

        // Khóa product_variants tăng dần và kiểm tra toàn bộ SKU (all-or-nothing)
        inventoryPort.requireStock(variantQtyMap);

        Instant now = orderClock.now();
        order.setStatus(OrderStatus.CONFIRMED);
        orderRepository.saveAndFlush(order);
        historyRepository.saveAndFlush(new OrderStatusHistory(
            order.getId(),
            OrderStatus.CONFIRMED,
            admin.id(),
            "Xác nhận đơn COD và giữ trọn số lượng theo SKU.",
            now
        ));
        return assembler.toResponse(order);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public OrderResponse cancelOrder(Long orderId, OrderActor actor, String rawReason) {
        Order order = lockOrderOrThrow(orderId);
        if (!actor.isAdmin() && !order.getUserId().equals(actor.id())) {
            throw new AppException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Bạn không có quyền truy cập đơn hàng này.");
        }

        List<OrderItem> items = orderItemRepository.findByOrderIdOrderByIdAsc(orderId);
        if (!items.isEmpty()) {
            // Khóa SKU tăng dần để tuần tự hóa với thao tác bàn giao đồng thời (Ca 07)
            inventoryPort.lockVariantsAscending(items.stream().map(OrderItem::getVariantId).toList());
        }

        OrderStatus previous = order.getStatus();
        if (previous == OrderStatus.CANCELLED) {
            throw new AppException(HttpStatus.CONFLICT, "ORDER_ALREADY_CANCELLED", "Đơn hàng đã được hủy trước đó.");
        }
        if (previous != OrderStatus.PENDING && previous != OrderStatus.CONFIRMED) {
            throw new AppException(
                HttpStatus.CONFLICT,
                "CANNOT_CANCEL",
                "Không thể hủy đơn hàng sau khi đã bàn giao vận chuyển hoặc đã kết thúc."
            );
        }

        Instant now = orderClock.now();
        if (!actor.isAdmin()) {
            if (previous != OrderStatus.PENDING) {
                throw new AppException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN",
                    "Đơn hàng đã được xác nhận, vui lòng liên hệ cửa hàng để yêu cầu hủy."
                );
            }
            if (order.getPaymentMethod() == PaymentMethod.QR) {
                if (order.getReportedAt() != null) {
                    throw new AppException(
                        HttpStatus.BAD_REQUEST,
                        "QR_REPORTED",
                        "Bạn đã báo chuyển khoản, yêu cầu hủy cần đi qua cửa hàng."
                    );
                }
                if (order.getPaymentStatus() != PaymentStatus.UNPAID) {
                    throw new AppException(
                        HttpStatus.BAD_REQUEST,
                        "QR_UNDER_REVIEW",
                        "Đơn đang được cửa hàng đối chiếu thanh toán, yêu cầu hủy cần đi qua cửa hàng."
                    );
                }
                if (order.getPayBy() != null && !now.isBefore(order.getPayBy())) {
                    throw new AppException(
                        HttpStatus.BAD_REQUEST,
                        "QR_PAYBY_EXPIRED",
                        "Đã quá hạn chuyển khoản 15 phút, vui lòng chờ cửa hàng đối chiếu."
                    );
                }
            }
        }

        String reason = cleanOptional(rawReason);
        if (previous == OrderStatus.CONFIRMED && reason == null) {
            throw new AppException(
                HttpStatus.BAD_REQUEST,
                "REASON_REQUIRED",
                "Bắt buộc nhập lý do khi hủy đơn đã xác nhận."
            );
        }
        if (reason == null) {
            reason = actor.isAdmin() ? "Quản trị viên hủy đơn" : "Khách hàng tự hủy trước xác nhận";
        }

        order.setStatus(OrderStatus.CANCELLED);
        order.setCancelReason(reason);
        orderRepository.saveAndFlush(order);

        int flaggedRefundCount = 0;
        if (order.getPaymentMethod() == PaymentMethod.QR) {
            flaggedRefundCount = refundPort.markOrderTransactionsPendingRefund(
                order.getId(),
                "Chờ hoàn tiền do hủy đơn " + order.getOrderCode() + ": " + reason
            );
        }

        boolean releasedHold = previous == OrderStatus.CONFIRMED || order.getPaymentMethod() == PaymentMethod.QR;
        StringBuilder historyNote = new StringBuilder("Hủy đơn: ").append(reason).append(".");
        if (releasedHold) {
            historyNote.append(" Đã nhả lượng giữ hàng đúng một lần.");
        }
        if (flaggedRefundCount > 0) {
            historyNote.append(" Đã chuyển ").append(flaggedRefundCount).append(" giao dịch QR sang chờ hoàn tiền.");
        }

        historyRepository.saveAndFlush(new OrderStatusHistory(
            order.getId(),
            OrderStatus.CANCELLED,
            actor.id(),
            historyNote.toString(),
            now
        ));
        return assembler.toResponse(order);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public OrderResponse shipOrder(Long orderId, OrderActor admin, String rawTrackingCode) {
        Order order = lockOrderOrThrow(orderId);
        List<OrderItem> items = requireOrderItems(orderId);
        Map<Long, Integer> variantQtyMap = toVariantQuantityMap(items);

        // Khóa SKU tăng dần trước khi kiểm tra trạng thái/xuất kho (tránh deadlock và tranh chấp với hủy đơn - Ca 07)
        inventoryPort.lockVariantsAscending(variantQtyMap.keySet());

        if (order.getStatus() != OrderStatus.CONFIRMED) {
            throw new AppException(
                HttpStatus.CONFLICT,
                "INVALID_TRANSITION",
                "Chỉ được bàn giao vận chuyển cho đơn đang ở trạng thái Đã xác nhận."
            );
        }
        if (order.getPaymentMethod() == PaymentMethod.QR && order.getPaymentStatus() != PaymentStatus.PAID) {
            throw new AppException(
                HttpStatus.CONFLICT,
                "QR_UNPAID",
                "Không thể bàn giao đơn QR chưa đối chiếu đủ tiền."
            );
        }
        if (order.getPaymentMethod() == PaymentMethod.COD && order.getPaymentStatus() != PaymentStatus.UNPAID) {
            throw new AppException(
                HttpStatus.CONFLICT,
                "INVALID_PAYMENT_STATE",
                "Trạng thái thanh toán COD không hợp lệ trước khi bàn giao."
            );
        }

        inventoryPort.exportForOrder(
            order.getId(),
            variantQtyMap,
            admin.id(),
            "Xuất kho bàn giao đơn " + order.getOrderCode()
        );

        String trackingCode = cleanOptional(rawTrackingCode);
        Instant now = orderClock.now();
        order.setStatus(OrderStatus.SHIPPING);
        order.setTrackingCode(trackingCode);
        orderRepository.saveAndFlush(order);

        String codNote = order.getPaymentMethod() == PaymentMethod.QR
            ? "Thu hộ khi giao: 0 đ (đã thanh toán QR)."
            : "Thu hộ COD: " + order.getTotalDue() + " đ.";
        String trackingPart = trackingCode == null ? "" : " (mã vận chuyển: " + trackingCode + ")";
        historyRepository.saveAndFlush(new OrderStatusHistory(
            order.getId(),
            OrderStatus.SHIPPING,
            admin.id(),
            "Bàn giao vận chuyển" + trackingPart + ". " + codNote,
            now
        ));
        return assembler.toResponse(order);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public OrderResponse deliverOrder(Long orderId, OrderActor admin) {
        Order order = lockOrderOrThrow(orderId);
        if (order.getStatus() != OrderStatus.SHIPPING) {
            throw new AppException(
                HttpStatus.CONFLICT,
                "INVALID_TRANSITION",
                "Chỉ được xác nhận giao thành công cho đơn đang ở trạng thái Đang giao."
            );
        }

        Instant now = orderClock.now();
        order.setStatus(OrderStatus.DELIVERED);
        order.setDeliveredAt(now);
        if (order.getPaymentMethod() == PaymentMethod.COD) {
            order.setPaymentStatus(PaymentStatus.PAID);
            order.setPaidAt(now);
        }
        orderRepository.saveAndFlush(order);

        String note = order.getPaymentMethod() == PaymentMethod.COD
            ? "Giao thành công, thu COD " + order.getTotalDue() + " đ và bắt đầu tính bảo hành."
            : "Giao thành công (thu hộ 0 đ) và bắt đầu tính bảo hành.";
        historyRepository.saveAndFlush(new OrderStatusHistory(
            order.getId(),
            OrderStatus.DELIVERED,
            admin.id(),
            note,
            now
        ));
        return assembler.toResponse(order);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public OrderResponse markOrderReturning(Long orderId, OrderActor admin, String rawReason) {
        String reason = cleanOptional(rawReason);
        if (reason == null) {
            throw new AppException(HttpStatus.BAD_REQUEST, "REASON_REQUIRED", "Bắt buộc nhập lý do giao hàng thất bại.");
        }

        Order order = lockOrderOrThrow(orderId);
        if (order.getStatus() != OrderStatus.SHIPPING) {
            throw new AppException(
                HttpStatus.CONFLICT,
                "INVALID_TRANSITION",
                "Chỉ chuyển Chờ hàng về từ trạng thái Đang giao."
            );
        }

        Instant now = orderClock.now();
        order.setStatus(OrderStatus.RETURNING);
        orderRepository.saveAndFlush(order);
        historyRepository.saveAndFlush(new OrderStatusHistory(
            order.getId(),
            OrderStatus.RETURNING,
            admin.id(),
            reason,
            now
        ));
        return assembler.toResponse(order);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public OrderResponse completeOrderReturn(Long orderId, OrderActor admin, List<CompleteReturnLineRequest> lines) {
        if (lines == null || lines.isEmpty()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_RETURN_REQUEST", "Cần ít nhất một dòng kiểm tra hàng hoàn.");
        }

        Order order = lockOrderOrThrow(orderId);
        List<OrderItem> items = requireOrderItems(orderId);
        inventoryPort.lockVariantsAscending(items.stream().map(OrderItem::getVariantId).toList());

        if (order.getStatus() != OrderStatus.RETURNING) {
            throw new AppException(
                HttpStatus.CONFLICT,
                "INVALID_TRANSITION",
                "Đơn phải ở trạng thái Chờ hàng về mới được ghi nhận nhận lại hàng."
            );
        }

        Map<Long, CompleteReturnLineRequest> linesByVariant = new HashMap<>();
        for (CompleteReturnLineRequest line : lines) {
            if (line == null || line.variantId() == null) {
                throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_RETURN_REQUEST", "Dòng kiểm tra hàng hoàn không hợp lệ.");
            }
            if (linesByVariant.put(line.variantId(), line) != null) {
                throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_RETURN_REQUEST", "SKU bị trùng trong danh sách kiểm tra hàng hoàn.");
            }
        }

        Set<Long> expectedVariantIds = items.stream().map(OrderItem::getVariantId).collect(Collectors.toSet());
        if (!linesByVariant.keySet().equals(expectedVariantIds)) {
            throw new AppException(
                HttpStatus.BAD_REQUEST,
                "RETURN_ITEMS_MISMATCH",
                "Danh sách kiểm tra hàng hoàn phải khớp trọn bộ các SKU của đơn hàng."
            );
        }

        List<ReturnStockLineCommand> stockCommands = new ArrayList<>(items.size());
        int totalGood = 0;
        int totalDamaged = 0;
        for (OrderItem item : items) {
            CompleteReturnLineRequest reqLine = linesByVariant.get(item.getVariantId());
            if (reqLine.goodQty() < 0 || reqLine.damagedQty() < 0) {
                throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_RETURN_REQUEST", "Số lượng máy đạt và máy lỗi không được âm.");
            }
            if ((long) reqLine.goodQty() + (long) reqLine.damagedQty() != item.getQuantity()) {
                throw new AppException(
                    HttpStatus.BAD_REQUEST,
                    "RETURN_QTY_MISMATCH",
                    "SKU " + item.getSku() + ": tổng số máy đạt (" + reqLine.goodQty()
                        + ") và máy lỗi (" + reqLine.damagedQty() + ") phải bằng đúng " + item.getQuantity()
                        + ". Nếu chưa nhận đủ hàng, giữ đơn ở trạng thái Chờ hàng về."
                );
            }
            String note = cleanOptional(reqLine.note());
            if (reqLine.damagedQty() > 0 && note == null) {
                throw new AppException(
                    HttpStatus.BAD_REQUEST,
                    "REASON_REQUIRED",
                    "SKU " + item.getSku() + ": bắt buộc nhập lý do / biên bản kiểm tra khi có máy lỗi."
                );
            }
            String effectiveReason = note != null
                ? note
                : "Nhận hoàn đơn " + order.getOrderCode() + ": " + reqLine.goodQty() + " đạt, " + reqLine.damagedQty() + " lỗi";
            stockCommands.add(new ReturnStockLineCommand(
                item.getVariantId(),
                reqLine.goodQty(),
                reqLine.damagedQty(),
                effectiveReason
            ));
            totalGood += reqLine.goodQty();
            totalDamaged += reqLine.damagedQty();
        }

        inventoryPort.returnForOrder(order.getId(), stockCommands, admin.id());

        Instant now = orderClock.now();
        order.setStatus(OrderStatus.RETURNED);
        orderRepository.saveAndFlush(order);

        int flaggedRefundCount = 0;
        if (order.getPaymentMethod() == PaymentMethod.QR) {
            flaggedRefundCount = refundPort.markOrderTransactionsPendingRefund(
                order.getId(),
                "Chờ hoàn tiền sau nhận lại hàng hoàn đơn QR " + order.getOrderCode()
            );
        }

        StringBuilder note = new StringBuilder("Đã nhận đủ hàng hoàn: ")
            .append(totalGood).append(" máy đạt kiểm tra, ")
            .append(totalDamaged).append(" máy lỗi cách ly.");
        if (flaggedRefundCount > 0) {
            note.append(" Đã chuyển ").append(flaggedRefundCount).append(" giao dịch QR sang chờ hoàn tiền.");
        }

        historyRepository.saveAndFlush(new OrderStatusHistory(
            order.getId(),
            OrderStatus.RETURNED,
            admin.id(),
            note.toString(),
            now
        ));
        return assembler.toResponse(order);
    }

    private Order lockOrderOrThrow(Long orderId) {
        return orderRepository.findByIdForUpdate(orderId)
            .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Không tìm thấy đơn hàng."));
    }

    private List<OrderItem> requireOrderItems(Long orderId) {
        List<OrderItem> items = orderItemRepository.findByOrderIdOrderByIdAsc(orderId);
        if (items.isEmpty()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "EMPTY_ORDER_ITEMS", "Đơn hàng không có dòng sản phẩm nào.");
        }
        return items;
    }

    private static Map<Long, Integer> toVariantQuantityMap(List<OrderItem> items) {
        Map<Long, Integer> map = new TreeMap<>();
        for (OrderItem item : items) {
            map.put(item.getVariantId(), item.getQuantity());
        }
        return new LinkedHashMap<>(map);
    }

    private static String cleanOptional(String raw) {
        return (raw == null || raw.isBlank()) ? null : raw.trim();
    }
}
