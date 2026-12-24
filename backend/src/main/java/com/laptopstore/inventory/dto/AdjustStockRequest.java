package com.laptopstore.inventory.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record AdjustStockRequest(
    @NotNull(message = "variantId là bắt buộc.")
    Long variantId,
    @NotNull(message = "Chênh lệch kiểm kê là bắt buộc.")
    Integer delta,
    @NotBlank(message = "Lý do điều chỉnh kiểm kê không được để trống.")
    String reason
) {
}
