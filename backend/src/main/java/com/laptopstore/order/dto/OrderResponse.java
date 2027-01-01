package com.laptopstore.order.dto;

import com.laptopstore.order.entity.OrderStatus;
import com.laptopstore.order.entity.PaymentMethod;
import com.laptopstore.order.entity.PaymentStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import com.laptopstore.order.port.DeliverySnapshot;

public record OrderResponse(
    Long id,
    String orderCode,
    Long userId,
    UUID requestKey,
    String recipientName,
    String recipientPhone,
    String shippingAddress,
    PaymentMethod paymentMethod,
    OrderStatus status,
    PaymentStatus paymentStatus,
    Long voucherId,
    String voucherCode,
    long subtotal,
    long discountAmount,
    long shippingFee,
    long totalDue,
    String transferCode,
    Instant payBy,
    Instant holdUntil,
    Instant reportedAt,
    Instant paidAt,
    String shippingTrackingCode,
    String cancelReason,
    String failureReason,
    Instant deliveredAt,
    Instant createdAt,
    boolean customerCancellable,
    OrderMoneySummary money,
    List<OrderItemResponse> items,
    List<OrderStatusHistoryResponse> history,
    DeliverySnapshot delivery
) {
    public OrderResponse {
        items = items == null ? List.of() : List.copyOf(items);
        history = history == null ? List.of() : List.copyOf(history);
    }
}
