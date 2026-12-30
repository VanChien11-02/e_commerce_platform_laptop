package com.laptopstore.order.port;

import java.time.Instant;
import java.util.List;

public record QrOrderQueueProjection(
    Long orderId,
    String orderCode,
    Long userId,
    String status,
    String paymentStatus,
    String transferCode,
    Long totalDue,
    Instant createdAt,
    Instant payBy,
    Instant holdUntil,
    Instant reportedAt,
    OrderPaymentDetailProjection.OrderMoneyProjection money,
    List<OrderPaymentDetailProjection.OrderItemProjection> items
) {
    public QrOrderQueueProjection {
        items = items == null ? List.of() : List.copyOf(items);
    }
}
