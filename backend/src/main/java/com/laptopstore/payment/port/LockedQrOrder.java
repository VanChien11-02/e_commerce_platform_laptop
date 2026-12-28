package com.laptopstore.payment.port;

import java.time.Instant;

public record LockedQrOrder(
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
