package com.laptopstore.catalog;

import com.laptopstore.catalog.dto.AdminVariantResponse;
import com.laptopstore.catalog.dto.PublicProductDetailResponse;
import com.laptopstore.catalog.dto.SaveProductRequest;
import com.laptopstore.catalog.dto.SaveVariantRequest;
import com.laptopstore.catalog.dto.SkuInventoryRow;
import com.laptopstore.catalog.dto.VariantSnapshot;
import com.laptopstore.catalog.entity.Brand;
import com.laptopstore.catalog.entity.Category;
import com.laptopstore.catalog.entity.Cpu;
import com.laptopstore.catalog.entity.Gpu;
import com.laptopstore.catalog.entity.GpuType;
import com.laptopstore.catalog.entity.Product;
import com.laptopstore.catalog.entity.ProductVariant;
import com.laptopstore.catalog.repository.BrandRepository;
import com.laptopstore.catalog.repository.CatalogReadRepository;
import com.laptopstore.catalog.repository.CategoryRepository;
import com.laptopstore.catalog.repository.CpuRepository;
import com.laptopstore.catalog.repository.GpuRepository;
import com.laptopstore.catalog.repository.ProductImageRepository;
import com.laptopstore.catalog.repository.ProductRepository;
import com.laptopstore.catalog.repository.ProductVariantRepository;
import com.laptopstore.catalog.service.CatalogService;
import com.laptopstore.common.exception.AppException;
import jakarta.persistence.EntityManager;
import java.sql.SQLException;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CatalogServiceTest {

    @Mock BrandRepository brandRepository;
    @Mock CategoryRepository categoryRepository;
    @Mock CpuRepository cpuRepository;
    @Mock GpuRepository gpuRepository;
    @Mock ProductRepository productRepository;
    @Mock ProductImageRepository productImageRepository;
    @Mock ProductVariantRepository variantRepository;
    @Mock CatalogReadRepository catalogReadRepository;
    @Mock EntityManager entityManager;

    @InjectMocks CatalogService service;

    private Brand brand;
    private Category category;
    private Cpu cpu;
    private Gpu gpu;
    private Product product;
    private ProductVariant variant;

    @BeforeEach
    void setUp() {
        brand = new Brand("Dell");
        ReflectionTestUtils.setField(brand, "id", 1L);
        category = new Category("Lập trình");
        ReflectionTestUtils.setField(category, "id", 10L);
        cpu = new Cpu("Intel", "Core i5", "13420H");
        ReflectionTestUtils.setField(cpu, "id", 20L);
        gpu = new Gpu("Intel", "Iris Xe Graphics", GpuType.INTEGRATED);
        ReflectionTestUtils.setField(gpu, "id", 30L);
        product = new Product(brand, "Dell A15", "dell-a15", "Desc", "15.6 FHD", 1400, true);
        ReflectionTestUtils.setField(product, "id", 100L);
        product.getCategories().add(category);
        variant = new ProductVariant(product, "A15-32", cpu, 32, 512, gpu, "Bạc", 17_900_000L, null, 12, true);
        ReflectionTestUtils.setField(variant, "id", 200L);
    }

    @Test
    void createVariantRejectsSalePriceGreaterOrEqualListPrice() {
        SaveVariantRequest req = new SaveVariantRequest("A15-32X", 20L, 32, 512, 30L, "Bạc", 17_900_000L, 17_900_000L, 12, true);

        assertThatThrownBy(() -> service.createVariant(100L, req))
            .isInstanceOf(AppException.class)
            .extracting(e -> ((AppException) e).errorCode().code())
            .isEqualTo("INVALID_PRICE");
    }

    @Test
    void createVariantRejectsDuplicateSku() {
        when(productRepository.findById(100L)).thenReturn(Optional.of(product));
        when(variantRepository.existsBySku("A15-32")).thenReturn(true);

        SaveVariantRequest req = new SaveVariantRequest("A15-32", 20L, 32, 512, 30L, "Bạc", 17_900_000L, null, 12, true);

        assertThatThrownBy(() -> service.createVariant(100L, req))
            .isInstanceOf(AppException.class)
            .satisfies(e -> {
                AppException ex = (AppException) e;
                assertThat(ex.errorCode().status()).isEqualTo(HttpStatus.CONFLICT);
                assertThat(ex.errorCode().code()).isEqualTo("VARIANT_SKU_EXISTS");
            });
    }

    @Test
    void createVariantRejectsDuplicateConfiguration() {
        when(productRepository.findById(100L)).thenReturn(Optional.of(product));
        when(variantRepository.existsBySku("A15-DUP")).thenReturn(false);
        when(cpuRepository.findById(20L)).thenReturn(Optional.of(cpu));
        when(gpuRepository.findById(30L)).thenReturn(Optional.of(gpu));
        when(variantRepository.existsConfig(100L, 20L, 32, 512, 30L, "bạc")).thenReturn(true);

        SaveVariantRequest req = new SaveVariantRequest("A15-DUP", 20L, 32, 512, 30L, "  bạc ", 17_900_000L, null, 12, true);

        assertThatThrownBy(() -> service.createVariant(100L, req))
            .isInstanceOf(AppException.class)
            .extracting(e -> ((AppException) e).errorCode().code())
            .isEqualTo("VARIANT_CONFIG_EXISTS");
    }

    @Test
    void createProductMapsSlugUniqueConstraintRaceTo409() {
        when(productRepository.existsBySlug("new-laptop")).thenReturn(false);
        when(brandRepository.findById(1L)).thenReturn(Optional.of(brand));
        when(categoryRepository.findAllById(any())).thenReturn(List.of(category));
        var cve = new ConstraintViolationException("dup", new SQLException("dup", "23505"), "products_slug_key");
        when(productRepository.saveAndFlush(any(Product.class)))
            .thenThrow(new DataIntegrityViolationException("dup", cve));

        SaveProductRequest req = new SaveProductRequest(1L, "New", "new-laptop", "Mô tả", "14 FHD", 1300, true, List.of(10L), List.of());

        assertThatThrownBy(() -> service.createProduct(req))
            .isInstanceOf(AppException.class)
            .satisfies(e -> {
                AppException ex = (AppException) e;
                assertThat(ex.errorCode().status()).isEqualTo(HttpStatus.CONFLICT);
                assertThat(ex.errorCode().code()).isEqualTo("PRODUCT_SLUG_EXISTS");
            });
    }

    @Test
    void createProductRethrowsUnknownDataIntegrityViolation() {
        when(productRepository.existsBySlug("new-laptop")).thenReturn(false);
        when(brandRepository.findById(1L)).thenReturn(Optional.of(brand));
        when(categoryRepository.findAllById(any())).thenReturn(List.of(category));
        var cve = new ConstraintViolationException("fk", new SQLException("fk", "23503"), "some_other_fk");
        var original = new DataIntegrityViolationException("fk", cve);
        when(productRepository.saveAndFlush(any(Product.class))).thenThrow(original);

        SaveProductRequest req = new SaveProductRequest(1L, "New", "new-laptop", "Mô tả", "14 FHD", 1300, true, List.of(10L), List.of());

        assertThatThrownBy(() -> service.createProduct(req)).isSameAs(original);
    }

    @Test
    void createVariantMapsExactUniqueConstraintsAndRethrowsUnknown() {
        when(productRepository.findById(100L)).thenReturn(Optional.of(product));
        when(variantRepository.existsBySku(any())).thenReturn(false);
        when(cpuRepository.findById(20L)).thenReturn(Optional.of(cpu));
        when(gpuRepository.findById(30L)).thenReturn(Optional.of(gpu));
        when(variantRepository.existsConfig(any(), any(), any(), any(), any(), any())).thenReturn(false);

        SaveVariantRequest req = new SaveVariantRequest("NEW-SKU", 20L, 64, 512, 30L, "Đen", 20_000_000L, null, 12, true);

        var skuErr = new ConstraintViolationException("sku", new SQLException("sku", "23505"), "product_variants_sku_key");
        when(variantRepository.saveAndFlush(any(ProductVariant.class))).thenThrow(new DataIntegrityViolationException("sku", skuErr));
        assertThatThrownBy(() -> service.createVariant(100L, req))
            .isInstanceOf(AppException.class)
            .extracting(e -> ((AppException) e).errorCode().code())
            .isEqualTo("VARIANT_SKU_EXISTS");

        var cfgErr = new ConstraintViolationException("cfg", new SQLException("cfg", "23505"), "variant_config_unique");
        when(variantRepository.saveAndFlush(any(ProductVariant.class))).thenThrow(new DataIntegrityViolationException("cfg", cfgErr));
        assertThatThrownBy(() -> service.createVariant(100L, req))
            .isInstanceOf(AppException.class)
            .extracting(e -> ((AppException) e).errorCode().code())
            .isEqualTo("VARIANT_CONFIG_EXISTS");

        var unknown = new DataIntegrityViolationException("other",
            new ConstraintViolationException("other", new SQLException("other", "23503"), "other_constraint"));
        when(variantRepository.saveAndFlush(any(ProductVariant.class))).thenThrow(unknown);
        assertThatThrownBy(() -> service.createVariant(100L, req)).isSameAs(unknown);
    }

    @Test
    void createProductDeduplicatesRepeatedCategoryIds() {
        when(productRepository.existsBySlug("new-laptop")).thenReturn(false);
        when(brandRepository.findById(1L)).thenReturn(Optional.of(brand));
        when(categoryRepository.findAllById(any())).thenReturn(List.of(category));
        when(productRepository.saveAndFlush(any(Product.class))).thenAnswer(inv -> {
            Product saved = inv.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 101L);
            return saved;
        });
        when(variantRepository.findByProductIdOrderByIdAsc(101L)).thenReturn(List.of());

        SaveProductRequest req = new SaveProductRequest(1L, "New", "new-laptop", "Mô tả", "14 FHD", 1300, true, List.of(10L, 10L), List.of());

        var res = service.createProduct(req);
        assertThat(res.categoryIds()).containsExactly(10L);
    }

    @Test
    void updateVariantWithHistoryAllowsPriceAndCaseInsensitiveColorTrim() {
        when(catalogReadRepository.lockVariantForUpdate(200L)).thenReturn(true);
        when(variantRepository.findById(200L)).thenReturn(Optional.of(variant));
        when(catalogReadRepository.getInventoryByVariantIds(List.of(200L)))
            .thenReturn(Map.of(200L, new SkuInventoryRow(200L, "A15-32", 2, 0, 0, 2)));

        SaveVariantRequest req = new SaveVariantRequest("A15-32", 20L, 32, 512, 30L, "  BẠC  ", 18_500_000L, 17_500_000L, 24, true);

        AdminVariantResponse res = service.updateVariant(200L, req);
        assertThat(res.listPrice()).isEqualTo(18_500_000L);
        assertThat(res.salePrice()).isEqualTo(17_500_000L);
        assertThat(res.effectivePrice()).isEqualTo(17_500_000L);
    }

    @Test
    void updateVariantWithHistoryBlocksChangingConfig() {
        when(catalogReadRepository.lockVariantForUpdate(200L)).thenReturn(true);
        when(variantRepository.findById(200L)).thenReturn(Optional.of(variant));
        when(catalogReadRepository.hasVariantHistory(200L)).thenReturn(true);

        SaveVariantRequest req = new SaveVariantRequest("A15-32", 20L, 16, 512, 30L, "Bạc", 17_900_000L, null, 12, true);

        assertThatThrownBy(() -> service.updateVariant(200L, req))
            .isInstanceOf(AppException.class)
            .satisfies(e -> {
                AppException ex = (AppException) e;
                assertThat(ex.errorCode().status()).isEqualTo(HttpStatus.CONFLICT);
                assertThat(ex.errorCode().code()).isEqualTo("VARIANT_LOCKED_BY_HISTORY");
            });
    }

    @Test
    void publicProductDetailReturns404WhenProductInactive() {
        product.setActive(false);
        when(productRepository.findBySlug("dell-a15")).thenReturn(Optional.of(product));

        assertThatThrownBy(() -> service.getPublicProductDetail("dell-a15"))
            .isInstanceOf(AppException.class)
            .satisfies(e -> assertThat(((AppException) e).errorCode().status()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void publicProductDetailExcludesInactiveVariants() {
        ProductVariant inactiveVar = new ProductVariant(product, "A15-OFF", cpu, 8, 512, gpu, "Đen", 14_000_000L, null, 12, false);
        ReflectionTestUtils.setField(inactiveVar, "id", 201L);
        when(productRepository.findBySlug("dell-a15")).thenReturn(Optional.of(product));
        when(variantRepository.findByProductIdOrderByIdAsc(100L)).thenReturn(List.of(variant, inactiveVar));
        when(catalogReadRepository.getInventoryByVariantIds(eq(List.of(200L))))
            .thenReturn(Map.of(200L, new SkuInventoryRow(200L, "A15-32", 3, 1, 1, 1)));

        PublicProductDetailResponse res = service.getPublicProductDetail("dell-a15");
        assertThat(res.variants()).hasSize(1);
        assertThat(res.variants().get(0).sku()).isEqualTo("A15-32");
        assertThat(res.variants().get(0).availableQty()).isEqualTo(1L);
    }

    @Test
    void setVariantActiveIsIdempotent() {
        when(catalogReadRepository.lockVariantForUpdate(200L)).thenReturn(true);
        when(variantRepository.findById(200L)).thenReturn(Optional.of(variant));
        when(catalogReadRepository.getInventoryByVariantIds(List.of(200L)))
            .thenReturn(Map.of(200L, new SkuInventoryRow(200L, "A15-32", 1, 0, 0, 1)));

        AdminVariantResponse first = service.setVariantActive(200L, false);
        AdminVariantResponse second = service.setVariantActive(200L, false);
        assertThat(first.active()).isFalse();
        assertThat(second.active()).isFalse();
    }

    @Test
    void getVariantForOrderDelegatesDirectlyToReadRepository() {
        VariantSnapshot expected = new VariantSnapshot(
            200L, 100L, "A15-32", "Dell A15", "Intel Core i5 13420H · 32 GB RAM",
            17_900_000L, null, 17_900_000L, 12, true, true
        );
        when(catalogReadRepository.findVariantSnapshotById(200L)).thenReturn(Optional.of(expected));

        assertThat(service.getVariantForOrder(200L)).isEqualTo(expected);
    }
}
