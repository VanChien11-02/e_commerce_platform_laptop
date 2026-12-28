package com.laptopstore.catalog.dto;

public record VariantSnapshot(
    Long variantId,
    Long productId,
    String sku,
    String productName,
    String configuration,
    Long listPrice,
    Long salePrice,
    Long effectivePrice,
    int warrantyMonths,
    boolean productActive,
    boolean variantActive
) {
}
