package com.laptopstore.catalog.controller;

import com.laptopstore.catalog.dto.CatalogFilter;
import com.laptopstore.catalog.dto.CatalogMetadataResponse;
import com.laptopstore.catalog.dto.CatalogProductMatchResponse;
import com.laptopstore.catalog.dto.PublicProductDetailResponse;
import com.laptopstore.catalog.entity.GpuType;
import com.laptopstore.catalog.service.CatalogService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class CatalogController {
    private final CatalogService catalogService;

    public CatalogController(CatalogService catalogService) {
        this.catalogService = catalogService;
    }

    @GetMapping("/catalog/metadata")
    public CatalogMetadataResponse getMetadata() {
        return catalogService.getMetadata();
    }

    @GetMapping("/products")
    public List<CatalogProductMatchResponse> listProducts(
        @RequestParam(required = false) String q,
        @RequestParam(required = false) Long brandId,
        @RequestParam(required = false) Long categoryId,
        @RequestParam(required = false) Long cpuId,
        @RequestParam(required = false) Long gpuId,
        @RequestParam(required = false) GpuType gpuType,
        @RequestParam(required = false) Integer ramGb,
        @RequestParam(required = false) Integer ssdGb,
        @RequestParam(required = false) Long minPrice,
        @RequestParam(required = false) Long maxPrice,
        @RequestParam(defaultValue = "price_asc") String sort,
        @RequestParam(defaultValue = "false") boolean includeOutOfStock
    ) {
        CatalogFilter filter = new CatalogFilter(
            q, brandId, categoryId, cpuId, gpuId, gpuType, ramGb, ssdGb, minPrice, maxPrice, sort, includeOutOfStock
        );
        return catalogService.filterProducts(filter);
    }

    @GetMapping("/products/{slug}")
    public PublicProductDetailResponse getProductDetail(@PathVariable String slug) {
        return catalogService.getPublicProductDetail(slug);
    }
}
