package com.laptopstore.inventory.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record ImportBatchLineRequest(
    @NotNull(message = "variantId là bắt buộc.")
    Long variantId,
    @NotNull(message = "Số lượng nhập là bắt buộc.")
    @Positive(message = "Số lượng nhập phải lớn hơn 0.")
    Integer quantity,
    @NotNull(message = "Đơn giá vốn là bắt buộc.")
    @Positive(message = "Đơn giá vốn phải lớn hơn 0.")
    Long unitCost
) {
}
