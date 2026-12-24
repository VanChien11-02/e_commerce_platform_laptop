package com.laptopstore.inventory.dto;

import java.util.List;

public record ImportStockBatchResponse(
    String referenceCode,
    Long supplierId,
    boolean replayed,
    List<StockMovementResponse> movements
) {
}
