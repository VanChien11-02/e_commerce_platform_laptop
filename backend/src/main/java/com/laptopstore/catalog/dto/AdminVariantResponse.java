package com.laptopstore.catalog.dto;

import com.laptopstore.catalog.entity.GpuType;

public record AdminVariantResponse(
    Long id,
    Long productId,
    String sku,
    Long cpuId,
    String cpuBrand,
    String cpuSeries,
    String cpuModel,
    Integer ramGb,
    Integer ssdGb,
    Long gpuId,
    String gpuBrand,
    String gpuModel,
    GpuType gpuType,
    String color,
    Long listPrice,
    Long salePrice,
    Long effectivePrice,
    Integer warrantyMonths,
    boolean active,
    long onHand,
    long temporaryQty,
    long confirmedQty,
    long availableQty
) {
}
