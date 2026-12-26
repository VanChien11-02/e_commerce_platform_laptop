package com.laptopstore.payment.port;

import java.time.Instant;

public record QrSessionTerms(
    Instant createdAt,
    Instant payBy,
    Instant holdUntil,
    String transferCode
) {
}
