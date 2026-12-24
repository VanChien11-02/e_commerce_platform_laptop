package com.laptopstore.catalog;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.laptopstore.catalog.dto.VariantSnapshot;
import com.laptopstore.catalog.service.CatalogService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Kiểm thử đường ghi THẬT trên PostgreSQL (KHÔNG gắn @Transactional)
 * để lộ lỗi lazy loading (open-in-view=false), flush ảnh cùng position, createdAt và khóa lịch sử.
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "IT_DB_URL", matches = ".+")
@TestPropertySource(properties = {
    "spring.datasource.url=${IT_DB_URL}",
    "spring.datasource.username=${IT_DB_USERNAME}",
    "spring.datasource.password=${IT_DB_PASSWORD}"
})
class CatalogApiPostgresTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired JdbcTemplate jdbc;
    @Autowired CatalogService catalogService;

    @Test
    @WithMockUser(roles = "ADMIN")
    void fullWritePathReplaceImagesToggleVariantHistoryLockAndSnapshot() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        String slug = "api-test-" + suffix.toLowerCase();

        Long brandId = jdbc.queryForObject(
            "INSERT INTO brands(name) VALUES (?) RETURNING id", Long.class, "BrandAPI-" + suffix);
        Long catId = jdbc.queryForObject(
            "INSERT INTO categories(name) VALUES (?) RETURNING id", Long.class, "CatAPI-" + suffix);
        Long cpuId = jdbc.queryForObject(
            "INSERT INTO cpus(brand, series, model) VALUES ('Intel', 'Core i5', ?) RETURNING id", Long.class, "CPU-" + suffix);
        Long gpuId = jdbc.queryForObject(
            "INSERT INTO gpus(brand, model, type) VALUES ('Intel', ?, 'INTEGRATED') RETURNING id", Long.class, "GPU-" + suffix);
        Long adminUserId = jdbc.queryForObject(
            "INSERT INTO users(email, password_hash, full_name, role) VALUES (?, 'hash', 'Admin', 'ADMIN') RETURNING id",
            Long.class, "api-admin-" + suffix.toLowerCase() + "@example.test");
        Long supplierId = jdbc.queryForObject(
            "INSERT INTO suppliers(code, name) VALUES (?, ?) RETURNING id", Long.class, "SUPAPI-" + suffix, "Sup " + suffix);

        // 1. Tạo product kèm 2 ảnh ở position 0, 1 (kể cả categoryIds trùng để kiểm dedup)
        String createProdJson = """
            {
              "brandId": %d,
              "name": "Laptop API %s",
              "slug": "%s",
              "description": "Mô tả thử nghiệm",
              "screen": "15.6 FHD",
              "weightGrams": 1450,
              "active": true,
              "categoryIds": [%d, %d],
              "images": [
                { "url": "/images/old-0.svg", "altText": "Old 0", "position": 0 },
                { "url": "/images/old-1.svg", "altText": "Old 1", "position": 1 }
              ]
            }
            """.formatted(brandId, suffix, slug, catId, catId);

        MvcResult createdProd = mvc.perform(post("/api/v1/admin/products")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(createProdJson))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.createdAt").isNotEmpty())
            .andExpect(jsonPath("$.images.length()").value(2))
            .andExpect(jsonPath("$.categoryIds.length()").value(1))
            .andReturn();

        JsonNode prodNode = objectMapper.readTree(createdProd.getResponse().getContentAsString());
        long productId = prodNode.get("id").asLong();

        // 2. Thêm 2 variant
        String sku1 = "SKU1-" + suffix;
        String sku2 = "SKU2-" + suffix;
        MvcResult v1Res = mvc.perform(post("/api/v1/admin/products/" + productId + "/variants")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "sku": "%s", "cpuId": %d, "ramGb": 16, "ssdGb": 512, "gpuId": %d,
                      "color": "Bạc", "listPrice": 16900000, "salePrice": null,
                      "warrantyMonths": 12, "active": true
                    }
                    """.formatted(sku1, cpuId, gpuId)))
            .andExpect(status().isCreated())
            .andReturn();
        long v1Id = objectMapper.readTree(v1Res.getResponse().getContentAsString()).get("id").asLong();

        MvcResult v2Res = mvc.perform(post("/api/v1/admin/products/" + productId + "/variants")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "sku": "%s", "cpuId": %d, "ramGb": 32, "ssdGb": 512, "gpuId": %d,
                      "color": "Bạc", "listPrice": 17900000, "salePrice": null,
                      "warrantyMonths": 12, "active": true
                    }
                    """.formatted(sku2, cpuId, gpuId)))
            .andExpect(status().isCreated())
            .andReturn();
        long v2Id = objectMapper.readTree(v2Res.getResponse().getContentAsString()).get("id").asLong();

        // 3. PUT thay ảnh ở CÙNG position 0, 1 (kiểm clear -> flush -> addAll không dính UNIQUE)
        mvc.perform(put("/api/v1/admin/products/" + productId)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "brandId": %d,
                      "name": "Laptop API %s Updated",
                      "slug": "%s",
                      "description": "Updated",
                      "screen": "15.6 FHD",
                      "weightGrams": 1450,
                      "active": true,
                      "categoryIds": [%d],
                      "images": [
                        { "url": "/images/new-0.svg", "altText": "New 0", "position": 0 },
                        { "url": "/images/new-1.svg", "altText": "New 1", "position": 1 }
                      ]
                    }
                    """.formatted(brandId, suffix, slug, catId)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.images[0].url").value("/images/new-0.svg"))
            .andExpect(jsonPath("$.images[1].url").value("/images/new-1.svg"));

        // 4. PATCH active=false 2 lần (idempotent) cho variant 2
        for (int i = 0; i < 2; i++) {
            mvc.perform(patch("/api/v1/admin/variants/" + v2Id + "/active")
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"active\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
        }

        // 5. GET public chỉ còn variant 1 và không lộ onHand/temporaryQty/confirmedQty
        mvc.perform(get("/api/v1/products/" + slug))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.variants.length()").value(1))
            .andExpect(jsonPath("$.variants[0].sku").value(sku1))
            .andExpect(jsonPath("$.variants[0].availableQty").value(0))
            .andExpect(jsonPath("$.variants[0].onHand").doesNotExist())
            .andExpect(jsonPath("$.variants[0].temporaryQty").doesNotExist())
            .andExpect(jsonPath("$.variants[0].confirmedQty").doesNotExist());

        // 6. GET admin vẫn thấy đủ 2 variant kèm 4 cột kho
        mvc.perform(get("/api/v1/admin/products/" + productId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.variants.length()").value(2))
            .andExpect(jsonPath("$.variants[0].onHand").exists())
            .andExpect(jsonPath("$.variants[1].active").value(false));

        // 7. Insert lịch sử IMPORT cho variant 1 -> đổi giá trả 200, đổi ramGb trả 409
        jdbc.update(
            "INSERT INTO stock_movements(variant_id, kind, delta, supplier_id, reference_code, unit_cost, actor_id) VALUES (?, 'IMPORT', 3, ?, ?, 15000000, ?)",
            v1Id, supplierId, "REFAPI-" + suffix, adminUserId
        );

        mvc.perform(put("/api/v1/admin/variants/" + v1Id)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "sku": "%s", "cpuId": %d, "ramGb": 16, "ssdGb": 512, "gpuId": %d,
                      "color": "  bạc ", "listPrice": 17200000, "salePrice": 16500000,
                      "warrantyMonths": 24, "active": true
                    }
                    """.formatted(sku1, cpuId, gpuId)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.effectivePrice").value(16_500_000))
            .andExpect(jsonPath("$.onHand").value(3));

        mvc.perform(put("/api/v1/admin/variants/" + v1Id)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "sku": "%s", "cpuId": %d, "ramGb": 32, "ssdGb": 512, "gpuId": %d,
                      "color": "Bạc", "listPrice": 17200000, "salePrice": 16500000,
                      "warrantyMonths": 24, "active": true
                    }
                    """.formatted(sku1, cpuId, gpuId)))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("VARIANT_LOCKED_BY_HISTORY"));

        // 8. Gọi trực tiếp getVariantForOrder để xác nhận SQL thật bypass persistence context
        VariantSnapshot snapshot = catalogService.getVariantForOrder(v1Id);
        assertThat(snapshot.sku()).isEqualTo(sku1);
        assertThat(snapshot.effectivePrice()).isEqualTo(16_500_000L);
        assertThat(snapshot.warrantyMonths()).isEqualTo(24);
        assertThat(snapshot.productActive()).isTrue();
        assertThat(snapshot.variantActive()).isTrue();
        assertThat(snapshot.configuration()).contains("16 GB RAM").contains("512 GB SSD");
    }
}
