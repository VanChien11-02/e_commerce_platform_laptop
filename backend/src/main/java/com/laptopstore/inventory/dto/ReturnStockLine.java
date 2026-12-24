package com.laptopstore.inventory.dto;

public record ReturnStockLine(
    Long variantId,
    int goodQty,
    int damagedQty,
    String reason
) {
}
