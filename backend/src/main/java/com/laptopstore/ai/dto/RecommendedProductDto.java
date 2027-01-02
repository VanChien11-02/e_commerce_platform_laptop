package com.laptopstore.ai.dto;

import java.util.List;

public record RecommendedProductDto(
    Long productId,
    Long variantId,
    String slug,
    String sku,
    String name,
    String brandName,
    List<String> categories,
    String cpu,
    String gpu,
    String gpuType,
    Integer ramGb,
    Integer ssdGb,
    String screen,
    Integer weightGrams,
    String color,
    Integer warrantyMonths,
    Long listPrice,
    Long salePrice,
    Long effectivePrice,
    Long discountAmount,
    Integer discountPercent,
    long availableQty,
    boolean inStock,
    boolean active,
    String description,
    String imageUrl,
    String productUrl,
    int matchScore,
    List<String> matchReasons
) {}
