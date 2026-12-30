package com.laptopstore.order.port;

import java.time.Instant;
import java.util.List;

public record OrderPaymentDetailProjection(
    Long orderId,
    String orderCode,
    Long userId,
    String status,
    String paymentMethod,
    String paymentStatus,
    String transferCode,
    Long totalDue,
    Instant createdAt,
    Instant payBy,
    Instant holdUntil,
    Instant reportedAt,
    Instant paidAt,
    String cancelReason,
    OrderMoneyProjection money,
    List<OrderItemProjection> items
) {
    public OrderPaymentDetailProjection {
        items = items == null ? List.of() : List.copyOf(items);
    }

    public record OrderMoneyProjection(
        Long totalDue,
        Long received,
        Long refundPending,
        Long refunded,
        Long collectOnDelivery
    ) {
    }

    public record OrderItemProjection(
        Long id,
        Long variantId,
        String sku,
        String productName,
        Integer quantity,
        Long unitPrice,
        Long lineTotal
    ) {
    }
}
