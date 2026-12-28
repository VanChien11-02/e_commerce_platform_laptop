package com.laptopstore.catalog.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.util.List;

public record SaveProductRequest(
    @NotNull(message = "Hãng sản xuất là bắt buộc.")
    Long brandId,
    @NotBlank(message = "Tên mẫu laptop không được để trống.")
    String name,
    @NotBlank(message = "Slug không được để trống.")
    String slug,
    String description,
    String screen,
    @Positive(message = "Khối lượng (gram) phải lớn hơn 0.")
    Integer weightGrams,
    @NotNull(message = "Trạng thái active là bắt buộc.")
    Boolean active,
    @NotEmpty(message = "Cần ít nhất một danh mục.")
    List<@NotNull Long> categoryIds,
    List<@NotNull(message = "Ảnh không được null.") @Valid ProductImageDto> images
) {
}
