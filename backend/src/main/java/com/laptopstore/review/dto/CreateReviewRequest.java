package com.laptopstore.review.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateReviewRequest(
    @NotNull(message = "Thiếu mã dòng đơn hàng cần đánh giá.")
    Long orderItemId,

    @NotNull(message = "Vui lòng chọn số sao đánh giá.")
    @Min(value = 1, message = "Điểm đánh giá từ 1 đến 5 sao.")
    @Max(value = 5, message = "Điểm đánh giá từ 1 đến 5 sao.")
    Integer rating,

    @NotBlank(message = "Vui lòng nhập nội dung đánh giá.")
    @Size(max = 2000, message = "Nội dung đánh giá tối đa 2000 ký tự.")
    String body
) {
}
