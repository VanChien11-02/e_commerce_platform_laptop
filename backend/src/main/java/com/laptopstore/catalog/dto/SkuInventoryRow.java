package com.laptopstore.catalog.dto;

public record SkuInventoryRow(
    Long variantId,
    String sku,
    long onHand,
    long temporaryQty,
    long confirmedQty,
    long availableQty
) {
}
