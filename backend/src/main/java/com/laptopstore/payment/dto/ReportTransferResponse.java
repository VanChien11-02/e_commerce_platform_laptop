package com.laptopstore.payment.dto;

import java.time.Instant;

public record ReportTransferResponse(
    Long orderId,
    String orderCode,
    String status,
    String paymentStatus,
    Instant reportedAt,
    Instant payBy,
    Instant holdUntil,
    boolean alreadyReported
) {
}
