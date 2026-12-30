package com.laptopstore.catalog.dto;

import java.time.Instant;
import java.util.List;

public record AdminProductSummaryResponse(
    Long id,
    Long brandId,
    String brandName,
    String name,
    String slug,
    String screen,
    Integer weightGrams,
    boolean active,
    Instant createdAt,
    List<Long> categoryIds,
    String coverImageUrl,
    int variantCount,
    int activeVariantCount,
    long totalAvailableQty
) {
}
