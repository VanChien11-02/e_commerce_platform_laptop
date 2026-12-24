package com.laptopstore.catalog.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record ProductImageDto(
    Long id,
    @NotBlank(message = "Đường dẫn ảnh không được để trống.")
    String url,
    String altText,
    @NotNull(message = "Vị trí ảnh là bắt buộc.")
    @Min(value = 0, message = "Vị trí ảnh phải >= 0.")
    Integer position
) {
}
