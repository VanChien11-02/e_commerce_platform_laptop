package com.laptopstore.catalog.dto;

import com.laptopstore.catalog.entity.GpuType;

import java.util.List;

public record CatalogProductMatchResponse(
    Long productId,
    String slug,
    String name,
    Long brandId,
    String brandName,
    String screen,
    Integer weightGrams,
    String coverImageUrl,
    List<Long> categoryIds,
    Long selectedVariantId,
    String selectedSku,
    String cpuModel,
    Integer ramGb,
    Integer ssdGb,
    String gpuModel,
    GpuType gpuType,
    String color,
    Long listPrice,
    Long salePrice,
    Long displayPrice,
    Integer warrantyMonths,
    long availableQty,
    int matchingVariantCount
) {
}
