package com.laptopstore.order.dto;

import java.time.LocalDate;

public record WarrantyItemResponse(
    Long orderItemId,
    Long orderId,
    String orderCode,
    Long variantId,
    String sku,
    String productName,
    String configuration,
    int quantity,
    int warrantyMonths,
    LocalDate startsOn,
    LocalDate expiresOn,
    boolean active
) {
}
