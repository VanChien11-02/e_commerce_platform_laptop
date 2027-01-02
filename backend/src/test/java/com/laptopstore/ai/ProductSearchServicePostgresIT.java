package com.laptopstore.ai;

import com.laptopstore.IntegrationDatabase;
import com.laptopstore.ai.service.ProductSearchService;
import com.laptopstore.ai.service.ProductSearchService.CatalogVariantCandidate;
import com.laptopstore.ai.service.ProductSearchService.SearchCriteria;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.JdbcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

@JdbcTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(ProductSearchService.class)
@ActiveProfiles("it")
class ProductSearchServicePostgresIT extends IntegrationDatabase {
    @Autowired
    ProductSearchService productSearchService;

    @Test
    void searchesSeededCatalogSafelyByBrandBudgetAndSpecs() {
        List<CatalogVariantCandidate> dellUnder20m = productSearchService.searchCandidates(new SearchCriteria(
            null,
            20_000_000L,
            "Dell",
            16,
            512,
            null,
            null,
            List.of(),
            true,
            10
        ));

        assertThat(dellUnder20m).isNotEmpty();
        assertThat(dellUnder20m).allSatisfy(c -> {
            assertThat(c.brandName()).isEqualToIgnoringCase("Dell");
            assertThat(c.effectivePrice()).isLessThanOrEqualTo(20_000_000L);
            assertThat(c.ramGb()).isGreaterThanOrEqualTo(16);
            assertThat(c.productUrl()).startsWith("/products/").contains("sku=" + c.sku());
        });
    }

    @Test
    void findsDedicatedGpuVariantsAndSkusFromDatabase() {
        List<CatalogVariantCandidate> dedicated = productSearchService.searchCandidates(new SearchCriteria(
            null,
            null,
            null,
            16,
            null,
            true,
            null,
            List.of(),
            true,
            10
        ));

        assertThat(dedicated).isNotEmpty();
        assertThat(dedicated).allSatisfy(c -> assertThat(c.gpuType()).isEqualTo("DEDICATED"));

        List<CatalogVariantCandidate> bySku = productSearchService.findBySkus(List.of("A15-16", "C16-16G"));
        assertThat(bySku).hasSize(2);
    }
}
