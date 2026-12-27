package com.laptopstore.catalog;

import com.laptopstore.IntegrationDatabase;
import com.laptopstore.catalog.dto.SaveProductRequest;
import com.laptopstore.catalog.dto.SaveVariantRequest;
import com.laptopstore.catalog.repository.ProductRepository;
import com.laptopstore.catalog.repository.ProductVariantRepository;
import com.laptopstore.catalog.service.CatalogService;
import com.laptopstore.common.exception.AppException;
import com.laptopstore.inventory.dto.SaveSupplierRequest;
import com.laptopstore.inventory.repository.SupplierRepository;
import com.laptopstore.inventory.service.InventoryService;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;

/**
 * Kiểm chứng trực tiếp tên constraint PostgreSQL 17 + Hibernate 6.6 (SQLSTATE 23505)
 * bằng cách spy bỏ qua kiểm tra existsBy... để DB thật tự ném lỗi trùng.
 */
@SpringBootTest
@ActiveProfiles("it")
class CatalogInventoryConstraintIT extends IntegrationDatabase {

    @Autowired CatalogService catalogService;
    @Autowired InventoryService inventoryService;
    @Autowired JdbcTemplate db;

    @MockitoSpyBean ProductRepository productRepository;
    @MockitoSpyBean ProductVariantRepository variantRepository;
    @MockitoSpyBean SupplierRepository supplierRepository;

    @Test
    void mapsAllFourRealPostgresUniqueConstraintsTo409BusinessCodes() {
        String suffix = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        String slug = "cst-" + suffix.toLowerCase();
        String sku = "CST-" + suffix;
        String supplierCode = "SUPCST-" + suffix;

        Long brandId = db.queryForObject("INSERT INTO brands(name) VALUES (?) RETURNING id", Long.class, "BrandC-" + suffix);
        Long catId = db.queryForObject("INSERT INTO categories(name) VALUES (?) RETURNING id", Long.class, "CatC-" + suffix);
        Long cpuId = db.queryForObject("INSERT INTO cpus(brand, series, model) VALUES ('Intel','Core i5',?) RETURNING id", Long.class, "CpuC-" + suffix);
        Long gpuId = db.queryForObject("INSERT INTO gpus(brand, model, type) VALUES ('Intel',?,'INTEGRATED') RETURNING id", Long.class, "GpuC-" + suffix);
        Long productId = db.queryForObject(
            "INSERT INTO products(brand_id, name, slug, description, screen, weight_grams, active) VALUES (?, ?, ?, '', '15.6 FHD', 1400, true) RETURNING id",
            Long.class, brandId, "ProdC-" + suffix, slug);
        db.update(
            "INSERT INTO product_variants(product_id, sku, cpu_id, ram_gb, ssd_gb, gpu_id, color, list_price, warranty_months, active) VALUES (?, ?, ?, 16, 512, ?, 'Bạc', 17000000, 12, true)",
            productId, sku, cpuId, gpuId);
        db.update("INSERT INTO suppliers(code, name, active) VALUES (?, ?, true)", supplierCode, "SupplierC-" + suffix);

        // 1. products_slug_key
        doReturn(false).when(productRepository).existsBySlug(slug);
        assertThatThrownBy(() -> catalogService.createProduct(
            new SaveProductRequest(brandId, "Dup Slug", slug, "desc", "14 FHD", 1300, true, List.of(catId), List.of())))
            .isInstanceOf(AppException.class)
            .satisfies(e -> {
                AppException ex = (AppException) e;
                assertThat(ex.errorCode().status()).isEqualTo(HttpStatus.CONFLICT);
                assertThat(ex.errorCode().code()).isEqualTo("PRODUCT_SLUG_EXISTS");
            });

        // 2. product_variants_sku_key (dùng cấu hình KHÁC: RAM 32 GB, màu Đen)
        doReturn(false).when(variantRepository).existsBySku(sku);
        assertThatThrownBy(() -> catalogService.createVariant(
            productId,
            new SaveVariantRequest(sku, cpuId, 32, 1024, gpuId, "Đen", 19_000_000L, null, 12, true)))
            .isInstanceOf(AppException.class)
            .satisfies(e -> {
                AppException ex = (AppException) e;
                assertThat(ex.errorCode().status()).isEqualTo(HttpStatus.CONFLICT);
                assertThat(ex.errorCode().code()).isEqualTo("VARIANT_SKU_EXISTS");
            });

        // 3. variant_config_unique (dùng SKU KHÁC, giữ nguyên cấu hình + màu trim/case-insensitive)
        String otherSku = "CST2-" + suffix;
        doReturn(false).when(variantRepository).existsBySku(otherSku);
        doReturn(false).when(variantRepository).existsConfig(anyLong(), anyLong(), anyInt(), anyInt(), anyLong(), anyString());
        assertThatThrownBy(() -> catalogService.createVariant(
            productId,
            new SaveVariantRequest(otherSku, cpuId, 16, 512, gpuId, "  bạc ", 18_000_000L, null, 12, true)))
            .isInstanceOf(AppException.class)
            .satisfies(e -> {
                AppException ex = (AppException) e;
                assertThat(ex.errorCode().status()).isEqualTo(HttpStatus.CONFLICT);
                assertThat(ex.errorCode().code()).isEqualTo("VARIANT_CONFIG_EXISTS");
            });

        // 4. suppliers_code_key
        doReturn(false).when(supplierRepository).existsByCode(any());
        assertThatThrownBy(() -> inventoryService.createSupplier(
            new SaveSupplierRequest(supplierCode, "Dup Sup", null, null, null, true)))
            .isInstanceOf(AppException.class)
            .satisfies(e -> {
                AppException ex = (AppException) e;
                assertThat(ex.errorCode().status()).isEqualTo(HttpStatus.CONFLICT);
                assertThat(ex.errorCode().code()).isEqualTo("SUPPLIER_CODE_EXISTS");
            });
    }
}
