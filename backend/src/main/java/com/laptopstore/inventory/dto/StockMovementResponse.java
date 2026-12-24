package com.laptopstore.inventory.dto;

import com.laptopstore.inventory.entity.StockMovementKind;

import java.time.Instant;

public record StockMovementResponse(
    Long id,
    Long variantId,
    String sku,
    StockMovementKind kind,
    int delta,
    int damagedQty,
    Long supplierId,
    String supplierCode,
    String referenceCode,
    Long unitCost,
    Long orderId,
    String reason,
    Long actorId,
    String actorName,
    Instant createdAt
) {
}
