package com.laptopstore.payment.dto;

import java.time.Instant;
import java.util.List;

public record QrOrderQueueItemResponse(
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
    OrderMoneyResponse money,
    List<OrderPaymentDetailResponse.OrderItemSummary> items
) {
    public QrOrderQueueItemResponse {
        items = items == null ? List.of() : List.copyOf(items);
    }
}
