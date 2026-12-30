package com.laptopstore.catalog.dto;

import com.laptopstore.catalog.entity.GpuType;

public record CatalogFilter(
    String q,
    Long brandId,
    Long categoryId,
    Long cpuId,
    Long gpuId,
    GpuType gpuType,
    Integer ramGb,
    Integer ssdGb,
    Long minPrice,
    Long maxPrice,
    String sort,
    boolean includeOutOfStock
) {
    public CatalogFilter {
        sort = (sort == null || sort.isBlank()) ? "price_asc" : sort.trim().toLowerCase();
    }
}
