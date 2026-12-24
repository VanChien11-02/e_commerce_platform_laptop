package com.laptopstore.catalog.dto;

import java.time.Instant;
import java.util.List;

public record AdminProductDetailResponse(
    Long id,
    Long brandId,
    String brandName,
    String name,
    String slug,
    String description,
    String screen,
    Integer weightGrams,
    boolean active,
    Instant createdAt,
    List<Long> categoryIds,
    List<ProductImageDto> images,
    List<AdminVariantResponse> variants
) {
}
