package com.laptopstore.review.dto;

import java.util.Map;

public record ProductReviewSummaryResponse(
    Long productId,
    long reviewCount,
    Double averageRating,
    Map<Integer, Long> ratingCounts
) {
    public ProductReviewSummaryResponse {
        ratingCounts = ratingCounts == null ? Map.of() : Map.copyOf(ratingCounts);
    }
}
