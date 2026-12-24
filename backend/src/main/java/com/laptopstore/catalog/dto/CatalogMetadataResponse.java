package com.laptopstore.catalog.dto;

import com.laptopstore.catalog.entity.GpuType;

import java.util.List;

public record CatalogMetadataResponse(
    List<BrandItem> brands,
    List<CategoryItem> categories,
    List<CpuItem> cpus,
    List<GpuItem> gpus
) {
    public record BrandItem(Long id, String name) {}

    public record CategoryItem(Long id, String name) {}

    public record CpuItem(Long id, String brand, String series, String model) {}

    public record GpuItem(Long id, String brand, String model, GpuType type) {}
}
