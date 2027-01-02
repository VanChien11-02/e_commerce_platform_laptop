package com.laptopstore.cart.dto;

import io.swagger.v3.oas.annotations.media.Schema;

public record CartLineResponse(
    Long id, Long variantId, Long productId, String productName, String slug, String sku,
    String configuration, int warrantyMonths, int quantity,
    @Schema(types = {"integer", "null"}, format = "int64", description = "VND; null khi đơn giá vượt miền số nguyên JSON an toàn") Long unitPrice,
    @Schema(types = {"integer", "null"}, format = "int64", description = "VND; null khi thành tiền vượt miền số nguyên JSON an toàn") Long lineTotal,
    long availableQty, boolean active, String coverImage
) {}
