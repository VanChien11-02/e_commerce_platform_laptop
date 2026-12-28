package com.laptopstore.review.dto;

import java.time.Instant;

public record PublicReviewResponse(
    Long id,
    String userName,
    String sku,
    String configuration,
    int rating,
    String body,
    Instant createdAt
) {
}
