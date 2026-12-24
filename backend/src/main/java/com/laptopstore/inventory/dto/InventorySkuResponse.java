package com.laptopstore.inventory.dto;

public record InventorySkuResponse(
    Long variantId,
    Long productId,
    String productName,
    String sku,
    String configuration,
    boolean active,
    long onHand,
    long temporaryQty,
    long confirmedQty,
    long availableQty
) {
}
