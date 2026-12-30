package com.laptopstore.review.dto;

import java.time.Instant;

public record ReviewResponse(
    Long id,
    Long orderItemId,
    Long orderId,
    Long productId,
    Long userId,
    String userName,
    String sku,
    String configuration,
    int rating,
    String body,
    boolean visible,
    Instant createdAt
) {
}
