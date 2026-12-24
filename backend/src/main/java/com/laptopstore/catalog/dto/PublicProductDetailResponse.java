package com.laptopstore.catalog.dto;

import com.laptopstore.catalog.entity.GpuType;

import java.util.List;

public record PublicProductDetailResponse(
    Long id,
    String slug,
    String name,
    Long brandId,
    String brandName,
    String description,
    String screen,
    Integer weightGrams,
    List<Long> categoryIds,
    List<ProductImageDto> images,
    List<PublicVariantItem> variants
) {
    /**
     * Public API chỉ trả availableQty, không lộ onHand/temporaryQty/confirmedQty.
     */
    public record PublicVariantItem(
        Long id,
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
        long availableQty
    ) {}
}
