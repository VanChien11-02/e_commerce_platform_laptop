package com.laptopstore.catalog;

import com.laptopstore.catalog.dto.CatalogFilter;
import com.laptopstore.catalog.dto.CatalogProductMatchResponse;
import com.laptopstore.catalog.entity.GpuType;
import com.laptopstore.catalog.repository.CatalogReadRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.JdbcTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@JdbcTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(CatalogReadRepository.class)
@EnabledIfEnvironmentVariable(named = "IT_DB_URL", matches = ".+")
@TestPropertySource(properties = {
    "spring.datasource.url=${IT_DB_URL}",
    "spring.datasource.username=${IT_DB_USERNAME}",
    "spring.datasource.password=${IT_DB_PASSWORD}",
    "spring.flyway.enabled=true"
})
class CatalogFilterPostgresTest {

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    CatalogReadRepository repository;

    private String suffix;
    private Long brandId;
    private Long catOneId;
    private Long catTwoId;
    private Long cpuId;
    private Long gpuIntId;
    private Long gpuDedId;
    private Long productAId;
    private Long productBId;
    private Long productInactiveId;
    private Long vA8;
    private Long vA16;
    private Long vA32;
    private Long vA16Inactive;
    private Long vB16;
    private Long vB32;
    private String skuA32;
    private String skuB32;
    private String specialKeyword;

    @BeforeEach
    void setUp() {
        suffix = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        String slugBase = suffix.toLowerCase();
        specialKeyword = "100%_Match-" + suffix;

        Long adminId = jdbc.queryForObject(
            "INSERT INTO users(email, password_hash, full_name, role) VALUES (?, 'hash', 'Test Admin', 'ADMIN') RETURNING id",
            Long.class,
            "admin-" + slugBase + "@example.test"
        );
        Long supplierId = jdbc.queryForObject(
            "INSERT INTO suppliers(code, name) VALUES (?, ?) RETURNING id",
            Long.class,
            "SUP-" + suffix,
            "Supplier " + suffix
        );

        brandId = jdbc.queryForObject(
            "INSERT INTO brands(name) VALUES (?) RETURNING id",
            Long.class,
            "Brand-" + suffix
        );
        catOneId = jdbc.queryForObject(
            "INSERT INTO categories(name) VALUES (?) RETURNING id",
            Long.class,
            "Cat1-" + suffix
        );
        catTwoId = jdbc.queryForObject(
            "INSERT INTO categories(name) VALUES (?) RETURNING id",
            Long.class,
            "Cat2-" + suffix
        );
        cpuId = jdbc.queryForObject(
            "INSERT INTO cpus(brand, series, model) VALUES ('Intel', 'Core i5', ?) RETURNING id",
            Long.class,
            "Model-" + suffix
        );
        gpuIntId = jdbc.queryForObject(
            "INSERT INTO gpus(brand, model, type) VALUES ('Intel', ?, 'INTEGRATED') RETURNING id",
            Long.class,
            "Int-" + suffix
        );
        gpuDedId = jdbc.queryForObject(
            "INSERT INTO gpus(brand, model, type) VALUES ('NVIDIA', ?, 'DEDICATED') RETURNING id",
            Long.class,
            "Ded-" + suffix
        );

        productAId = jdbc.queryForObject(
            "INSERT INTO products(brand_id, name, slug, description, screen, weight_grams, active) VALUES (?, ?, ?, '', '15.6 FHD', 1400, true) RETURNING id",
            Long.class, brandId, "Laptop A " + specialKeyword, "prod-a-" + slugBase
        );
        productBId = jdbc.queryForObject(
            "INSERT INTO products(brand_id, name, slug, description, screen, weight_grams, active) VALUES (?, ?, ?, '', '14 OLED', 1350, true) RETURNING id",
            Long.class, brandId, "Laptop B " + suffix, "prod-b-" + slugBase
        );
        productInactiveId = jdbc.queryForObject(
            "INSERT INTO products(brand_id, name, slug, description, screen, weight_grams, active) VALUES (?, ?, ?, '', '14 FHD', 1300, false) RETURNING id",
            Long.class, brandId, "Inactive " + suffix, "prod-off-" + slugBase
        );

        // productA thuộc cả 2 danh mục để kiểm tra EXISTS không nhân đôi matchingVariantCount
        jdbc.update("INSERT INTO product_categories(product_id, category_id) VALUES (?, ?), (?, ?)",
            productAId, catOneId, productAId, catTwoId);
        jdbc.update("INSERT INTO product_categories(product_id, category_id) VALUES (?, ?)", productBId, catOneId);
        jdbc.update("INSERT INTO product_images(product_id, url, alt_text, position) VALUES (?, '/img/a0.svg', 'A0', 0), (?, '/img/a1.svg', 'A1', 1)",
            productAId, productAId);

        vA8 = insertVariant(productAId, "A8-" + suffix, gpuIntId, 8, 512, "Bạc", 14_900_000L, null, true);
        vA16 = insertVariant(productAId, "A16-" + suffix, gpuIntId, 16, 512, "Bạc", 16_900_000L, null, true);
        skuA32 = "A32-" + suffix;
        vA32 = insertVariant(productAId, skuA32, gpuIntId, 32, 512, "Bạc", 17_900_000L, null, true);
        vA16Inactive = insertVariant(productAId, "A16OFF-" + suffix, gpuIntId, 16, 1024, "Đen", 15_500_000L, null, false);

        vB16 = insertVariant(productBId, "B16-" + suffix, gpuDedId, 16, 512, "Xám", 22_000_000L, 20_500_000L, true);
        skuB32 = "B32-" + suffix;
        vB32 = insertVariant(productBId, skuB32, gpuDedId, 32, 1024, "Xám", 25_000_000L, 23_000_000L, true);

        Long vInactiveProd = insertVariant(productInactiveId, "OFF-" + suffix, gpuIntId, 32, 512, "Trắng", 10_000_000L, null, true);

        // Nhập tồn: A8 = 0 (không nhập), còn lại >= 1
        String refCode = "REF-" + suffix;
        importStock(vA16, 2, supplierId, refCode, 15_000_000L, adminId);
        importStock(vA32, 1, supplierId, refCode, 16_000_000L, adminId);
        importStock(vA16Inactive, 3, supplierId, refCode, 14_000_000L, adminId);
        importStock(vB16, 2, supplierId, refCode, 18_000_000L, adminId);
        importStock(vB32, 2, supplierId, refCode, 20_000_000L, adminId);
        importStock(vInactiveProd, 5, supplierId, refCode, 9_000_000L, adminId);
    }

    private Long insertVariant(Long productId, String sku, Long gpuId, int ram, int ssd, String color, Long listPrice, Long salePrice, boolean active) {
        return jdbc.queryForObject(
            """
            INSERT INTO product_variants(product_id, sku, cpu_id, ram_gb, ssd_gb, gpu_id, color, list_price, sale_price, warranty_months, active)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 12, ?) RETURNING id
            """,
            Long.class, productId, sku, cpuId, ram, ssd, gpuId, color, listPrice, salePrice, active
        );
    }

    private void importStock(Long variantId, int qty, Long supplierId, String refCode, Long unitCost, Long adminId) {
        jdbc.update(
            """
            INSERT INTO stock_movements(variant_id, kind, delta, supplier_id, reference_code, unit_cost, actor_id)
            VALUES (?, 'IMPORT', ?, ?, ?, ?, ?)
            """,
            variantId, qty, supplierId, refCode, unitCost, adminId
        );
    }

    @Test
    void filtersSameSkuRam32Under18MillionReturnsOnlyA32() {
        CatalogFilter filter = new CatalogFilter(null, brandId, null, null, null, null, 32, null, null, 18_000_000L, "price_asc", false);

        List<CatalogProductMatchResponse> matches = repository.findMatchingProducts(filter);

        assertThat(matches).hasSize(1);
        CatalogProductMatchResponse m = matches.get(0);
        assertThat(m.productId()).isEqualTo(productAId);
        assertThat(m.selectedVariantId()).isEqualTo(vA32);
        assertThat(m.selectedSku()).isEqualTo(skuA32);
        assertThat(m.displayPrice()).isEqualTo(17_900_000L);
        assertThat(m.availableQty()).isEqualTo(1L);
        assertThat(m.matchingVariantCount()).isEqualTo(1);
        assertThat(m.coverImageUrl()).isEqualTo("/img/a0.svg");
        assertThat(m.categoryIds()).containsExactlyInAnyOrder(catOneId, catTwoId);
    }

    @Test
    void filtersSameSkuRam32Under17MillionReturnsEmptyWithoutLeakingA16() {
        CatalogFilter filter = new CatalogFilter(null, brandId, null, null, null, null, 32, null, null, 17_000_000L, "price_asc", false);

        List<CatalogProductMatchResponse> matches = repository.findMatchingProducts(filter);

        assertThat(matches).isEmpty();
    }

    @Test
    void sortPriceDescKeepsCheapestMatchingSkuPerProductAndReversesProductOrder() {
        CatalogFilter filter = new CatalogFilter(null, brandId, null, null, null, null, null, null, null, null, "price_desc", false);

        List<CatalogProductMatchResponse> matches = repository.findMatchingProducts(filter);

        assertThat(matches).hasSize(2);
        assertThat(matches.get(0).productId()).isEqualTo(productBId);
        assertThat(matches.get(0).selectedVariantId()).isEqualTo(vB16);
        assertThat(matches.get(0).displayPrice()).isEqualTo(20_500_000L);
        assertThat(matches.get(1).productId()).isEqualTo(productAId);
        assertThat(matches.get(1).selectedVariantId()).isEqualTo(vA16);
        assertThat(matches.get(1).displayPrice()).isEqualTo(16_900_000L);
    }

    @Test
    void categoryFilterUsesExistsWithoutDuplicatingMatchingVariantCount() {
        CatalogFilter filter = new CatalogFilter(null, brandId, catOneId, null, null, null, null, null, null, null, "price_asc", false);

        List<CatalogProductMatchResponse> matches = repository.findMatchingProducts(filter);

        assertThat(matches).hasSize(2);
        CatalogProductMatchResponse a = matches.stream().filter(m -> m.productId().equals(productAId)).findFirst().orElseThrow();
        assertThat(a.matchingVariantCount()).isEqualTo(2);
    }

    @Test
    void keywordSearchUsesStrposSoPercentAndUnderscoreAreLiteral() {
        CatalogFilter exact = new CatalogFilter("100%_match-" + suffix.toLowerCase(), brandId, null, null, null, null, null, null, null, null, "price_asc", false);
        assertThat(repository.findMatchingProducts(exact)).hasSize(1);

        // Nếu dùng LIKE thì "100XYZ" vẫn có thể match "%_"; dùng strpos thì KHÔNG match.
        CatalogFilter wildcardTrap = new CatalogFilter("100%_X", brandId, null, null, null, null, null, null, null, null, "price_asc", false);
        assertThat(repository.findMatchingProducts(wildcardTrap)).isEmpty();
    }

    @Test
    void includeOutOfStockControlsVisibilityOfZeroStockVariant() {
        CatalogFilter excludeOos = new CatalogFilter(null, brandId, null, null, null, null, 8, null, null, null, "price_asc", false);
        assertThat(repository.findMatchingProducts(excludeOos)).isEmpty();

        CatalogFilter includeOos = new CatalogFilter(null, brandId, null, null, null, null, 8, null, null, null, "price_asc", true);
        List<CatalogProductMatchResponse> matches = repository.findMatchingProducts(includeOos);
        assertThat(matches).hasSize(1);
        assertThat(matches.get(0).selectedVariantId()).isEqualTo(vA8);
        assertThat(matches.get(0).availableQty()).isEqualTo(0L);
    }

    @Test
    void inactiveProductsAndVariantsAreAlwaysExcludedAndGpuTypeFiltersCorrectly() {
        CatalogFilter all = new CatalogFilter(null, brandId, null, null, null, null, null, null, null, null, "price_asc", true);
        List<CatalogProductMatchResponse> matches = repository.findMatchingProducts(all);
        assertThat(matches).extracting(CatalogProductMatchResponse::productId)
            .containsExactlyInAnyOrder(productAId, productBId)
            .doesNotContain(productInactiveId);

        CatalogFilter dedicated = new CatalogFilter(null, brandId, null, null, null, GpuType.DEDICATED, 32, 1024, null, null, "price_asc", false);
        List<CatalogProductMatchResponse> dedMatches = repository.findMatchingProducts(dedicated);
        assertThat(dedMatches).hasSize(1);
        assertThat(dedMatches.get(0).selectedSku()).isEqualTo(skuB32);
    }
}
