package com.laptopstore.order.port;

import java.time.Instant;

public record LockedOrderPaymentView(
    Long id,
    String orderCode,
    Long userId,
    String status,
    String paymentMethod,
    String paymentStatus,
    Long totalDue,
    String transferCode,
    Instant createdAt,
    Instant payBy,
    Instant holdUntil,
    Instant reportedAt
) {
}
