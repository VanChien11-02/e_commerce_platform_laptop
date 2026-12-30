package com.laptopstore.review.dto;

import jakarta.validation.constraints.NotNull;

public record UpdateReviewVisibilityRequest(
    @NotNull(message = "Thiếu trạng thái hiển thị của đánh giá.")
    Boolean visible
) {
}
