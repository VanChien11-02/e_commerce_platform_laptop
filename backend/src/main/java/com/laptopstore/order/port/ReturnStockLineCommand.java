package com.laptopstore.order.port;

public record ReturnStockLineCommand(
    Long variantId,
    int goodQty,
    int damagedQty,
    String reason
) {
}
