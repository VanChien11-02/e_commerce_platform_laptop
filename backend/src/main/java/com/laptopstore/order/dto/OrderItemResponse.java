package com.laptopstore.order.dto;

import java.time.LocalDate;

public record OrderItemResponse(
    Long id,
    Long orderId,
    Long variantId,
    Long productId,
    String sku,
    String productName,
    String configuration,
    long unitPrice,
    int quantity,
    long lineTotal,
    int warrantyMonths,
    LocalDate warrantyStartsOn,
    LocalDate warrantyExpiresOn,
    Boolean warrantyActive,
    boolean reviewed
) {
}
