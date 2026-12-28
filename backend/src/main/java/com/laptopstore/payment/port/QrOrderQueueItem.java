package com.laptopstore.payment.port;

import java.time.Instant;
import java.util.List;

public record QrOrderQueueItem(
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
    OrderPaymentDetailView.OrderMoneyView money,
    List<OrderPaymentDetailView.OrderItemView> items
) {
    public QrOrderQueueItem {
        items = items == null ? List.of() : List.copyOf(items);
    }
}
