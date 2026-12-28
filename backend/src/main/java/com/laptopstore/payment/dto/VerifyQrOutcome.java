package com.laptopstore.payment.dto;

public enum VerifyQrOutcome {
    CONFIRMED,
    UNDERPAID_REVIEW_REQUIRED,
    EXPIRED_LATE_PAYMENT,
    CANCELLED_LATE_PAYMENT,
    DUPLICATE_PAYMENT_PENDING_REFUND
}
