package com.laptopstore.catalog.controller;

import com.laptopstore.catalog.dto.AdminProductDetailResponse;
import com.laptopstore.catalog.dto.AdminProductSummaryResponse;
import com.laptopstore.catalog.dto.AdminVariantResponse;
import com.laptopstore.catalog.dto.SaveProductRequest;
import com.laptopstore.catalog.dto.SaveVariantRequest;
import com.laptopstore.catalog.dto.UpdateActiveRequest;
import com.laptopstore.catalog.service.CatalogService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin")
public class AdminCatalogController {
    private final CatalogService catalogService;

    public AdminCatalogController(CatalogService catalogService) {
        this.catalogService = catalogService;
    }

    @GetMapping("/products")
    public List<AdminProductSummaryResponse> listProducts() {
        return catalogService.listAdminProducts();
    }

    @GetMapping("/products/{id}")
    public AdminProductDetailResponse getProduct(@PathVariable Long id) {
        return catalogService.getAdminProductDetail(id);
    }

    @PostMapping("/products")
    @ResponseStatus(HttpStatus.CREATED)
    public AdminProductDetailResponse createProduct(@Valid @RequestBody SaveProductRequest request) {
        return catalogService.createProduct(request);
    }

    @PutMapping("/products/{id}")
    public AdminProductDetailResponse updateProduct(@PathVariable Long id, @Valid @RequestBody SaveProductRequest request) {
        return catalogService.updateProduct(id, request);
    }

    @PostMapping("/products/{id}/variants")
    @ResponseStatus(HttpStatus.CREATED)
    public AdminVariantResponse createVariant(@PathVariable Long id, @Valid @RequestBody SaveVariantRequest request) {
        return catalogService.createVariant(id, request);
    }

    @PutMapping("/variants/{id}")
    public AdminVariantResponse updateVariant(@PathVariable Long id, @Valid @RequestBody SaveVariantRequest request) {
        return catalogService.updateVariant(id, request);
    }

    @PatchMapping("/variants/{id}/active")
    public AdminVariantResponse setVariantActive(@PathVariable Long id, @Valid @RequestBody UpdateActiveRequest request) {
        return catalogService.setVariantActive(id, request.active());
    }
}
