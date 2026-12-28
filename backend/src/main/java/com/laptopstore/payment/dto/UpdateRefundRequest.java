package com.laptopstore.payment.dto;

import com.laptopstore.payment.entity.RefundStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record UpdateRefundRequest(
    @NotNull RefundStatus status,
    @NotNull @Positive Long refundAmount,
    String refundReference,
    String note
) {
}
