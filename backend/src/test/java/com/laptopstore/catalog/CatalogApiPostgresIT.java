package com.laptopstore.catalog;

import com.fasterxml.jackson.databind.JsonNode;
import com.laptopstore.auth.SessionHttpTestSupport;
import com.laptopstore.catalog.dto.VariantSnapshot;
import com.laptopstore.catalog.service.CatalogService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Kiểm thử đường ghi + bảo mật JWT/CSRF thật trên PostgreSQL (KHÔNG gắn @Transactional).
 */
class CatalogApiPostgresIT extends SessionHttpTestSupport {

    @Autowired CatalogService catalogService;
    @Autowired PlatformTransactionManager txManager;

    private MockHttpServletResponse customer;
    private MockHttpServletResponse admin;
    private long adminId;

    @BeforeEach
    void prepareAccounts() throws Exception {
        customer = signIn(true);
        admin = registerOtherUser();
        adminId = body(admin).at("/user/id").asLong();
        db.update("UPDATE users SET role = 'ADMIN' WHERE id = ?", adminId);
    }

    private MockHttpServletRequestBuilder withAdminJwtAndCsrf(MockHttpServletRequestBuilder req) throws Exception {
        var csrf = admin.getCookie(CSRF);
        return req.secure(true)
            .cookie(csrf)
            .header(HEADER, csrf.getValue())
            .header("Authorization", "Bearer " + access(admin));
    }

    private MockHttpServletRequestBuilder withCustomerJwtAndCsrf(MockHttpServletRequestBuilder req) throws Exception {
        var csrf = customer.getCookie(CSRF);
        return req.secure(true)
            .cookie(csrf)
            .header(HEADER, csrf.getValue())
            .header("Authorization", "Bearer " + access(customer));
    }

    @Test
    void publicReadsWorkWithoutLoginAndAdminRequiresRoleAndCsrf() throws Exception {
        mvc.perform(get("/api/v1/catalog/metadata")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/products").param("includeOutOfStock", "true"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(org.hamcrest.Matchers.greaterThanOrEqualTo(6)));
        mvc.perform(get("/api/v1/products/dell-a15-gen13"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.slug").value("dell-a15-gen13"));

        var anonCsrf = mvc.perform(get("/api/v1/health")).andReturn().getResponse().getCookie(CSRF);
        mvc.perform(post("/api/v1/admin/products")
                .secure(true).cookie(anonCsrf).header(HEADER, anonCsrf.getValue())
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isUnauthorized());

        mvc.perform(withCustomerJwtAndCsrf(post("/api/v1/admin/products")
                .contentType(MediaType.APPLICATION_JSON).content("{}")))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        mvc.perform(post("/api/v1/admin/products")
                .header("Authorization", "Bearer " + access(admin))
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("CSRF_INVALID"));

        mvc.perform(withAdminJwtAndCsrf(post("/api/v1/admin/products")
                .contentType(MediaType.APPLICATION_JSON).content("{bad-json")))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("MALFORMED_JSON"));
    }

    @Test
    void fullWritePathReplaceImagesRejectNullImageUnknownFieldAndHistoryLock() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        String slug = "api-test-" + suffix.toLowerCase();

        Long brandId = db.queryForObject(
            "INSERT INTO brands(name) VALUES (?) RETURNING id", Long.class, "BrandAPI-" + suffix);
        Long catId = db.queryForObject(
            "INSERT INTO categories(name) VALUES (?) RETURNING id", Long.class, "CatAPI-" + suffix);
        Long cpuId = db.queryForObject(
            "INSERT INTO cpus(brand, series, model) VALUES ('Intel', 'Core i5', ?) RETURNING id", Long.class, "CPU-" + suffix);
        Long gpuId = db.queryForObject(
            "INSERT INTO gpus(brand, model, type) VALUES ('Intel', ?, 'INTEGRATED') RETURNING id", Long.class, "GPU-" + suffix);
        Long supplierId = db.queryForObject(
            "INSERT INTO suppliers(code, name) VALUES (?, ?) RETURNING id", Long.class, "SUPAPI-" + suffix, "Sup " + suffix);

        // 0. Tạo product với images: [null] -> 400 VALIDATION_ERROR (không phải 500)
        mvc.perform(withAdminJwtAndCsrf(post("/api/v1/admin/products")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "brandId": %d, "name": "Bad", "slug": "%s-null",
                      "active": true, "categoryIds": [%d], "images": [null]
                    }
                    """.formatted(brandId, slug, catId))))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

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

        MvcResult createdProd = mvc.perform(withAdminJwtAndCsrf(post("/api/v1/admin/products")
                .contentType(MediaType.APPLICATION_JSON).content(createProdJson)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.createdAt").isNotEmpty())
            .andExpect(jsonPath("$.images.length()").value(2))
            .andExpect(jsonPath("$.categoryIds.length()").value(1))
            .andReturn();

        JsonNode prodNode = json.readTree(createdProd.getResponse().getContentAsString());
        long productId = prodNode.get("id").asLong();

        // Trùng slug -> 409 PRODUCT_SLUG_EXISTS
        mvc.perform(withAdminJwtAndCsrf(post("/api/v1/admin/products")
                .contentType(MediaType.APPLICATION_JSON).content(createProdJson)))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("PRODUCT_SLUG_EXISTS"));

        // PUT với images: [null] -> 400 VALIDATION_ERROR và giữ nguyên ảnh cũ
        mvc.perform(withAdminJwtAndCsrf(put("/api/v1/admin/products/" + productId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "brandId": %d, "name": "Bad Update", "slug": "%s",
                      "active": true, "categoryIds": [%d], "images": [null]
                    }
                    """.formatted(brandId, slug, catId))))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        mvc.perform(get("/api/v1/admin/products/" + productId)
                .header("Authorization", "Bearer " + access(admin)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.images[0].url").value("/images/old-0.svg"))
            .andExpect(jsonPath("$.images[1].url").value("/images/old-1.svg"));

        // PUT thừa trường -> 400 VALIDATION_ERROR
        mvc.perform(withAdminJwtAndCsrf(put("/api/v1/admin/products/" + productId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "brandId": %d, "name": "Extra", "slug": "%s",
                      "active": true, "categoryIds": [%d], "images": [], "unknownField": 123
                    }
                    """.formatted(brandId, slug, catId))))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        // 2. Thêm 2 variant
        String sku1 = "SKU1-" + suffix;
        String sku2 = "SKU2-" + suffix;
        MvcResult v1Res = mvc.perform(withAdminJwtAndCsrf(post("/api/v1/admin/products/" + productId + "/variants")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "sku": "%s", "cpuId": %d, "ramGb": 16, "ssdGb": 512, "gpuId": %d,
                      "color": "Bạc", "listPrice": 16900000, "salePrice": null,
                      "warrantyMonths": 12, "active": true
                    }
                    """.formatted(sku1, cpuId, gpuId))))
            .andExpect(status().isCreated())
            .andReturn();
        long v1Id = json.readTree(v1Res.getResponse().getContentAsString()).get("id").asLong();

        // Trùng SKU -> 409 VARIANT_SKU_EXISTS
        mvc.perform(withAdminJwtAndCsrf(post("/api/v1/admin/products/" + productId + "/variants")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "sku": "%s", "cpuId": %d, "ramGb": 16, "ssdGb": 1024, "gpuId": %d,
                      "color": "Đen", "listPrice": 18900000, "salePrice": null,
                      "warrantyMonths": 12, "active": true
                    }
                    """.formatted(sku1, cpuId, gpuId))))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("VARIANT_SKU_EXISTS"));

        MvcResult v2Res = mvc.perform(withAdminJwtAndCsrf(post("/api/v1/admin/products/" + productId + "/variants")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "sku": "%s", "cpuId": %d, "ramGb": 32, "ssdGb": 512, "gpuId": %d,
                      "color": "Bạc", "listPrice": 17900000, "salePrice": null,
                      "warrantyMonths": 12, "active": true
                    }
                    """.formatted(sku2, cpuId, gpuId))))
            .andExpect(status().isCreated())
            .andReturn();
        long v2Id = json.readTree(v2Res.getResponse().getContentAsString()).get("id").asLong();

        // 3. PUT thay ảnh ở CÙNG position 0, 1
        mvc.perform(withAdminJwtAndCsrf(put("/api/v1/admin/products/" + productId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "brandId": %d, "name": "Laptop API %s Updated", "slug": "%s",
                      "description": "Updated", "screen": "15.6 FHD", "weightGrams": 1450,
                      "active": true, "categoryIds": [%d],
                      "images": [
                        { "url": "/images/new-0.svg", "altText": "New 0", "position": 0 },
                        { "url": "/images/new-1.svg", "altText": "New 1", "position": 1 }
                      ]
                    }
                    """.formatted(brandId, suffix, slug, catId))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.images[0].url").value("/images/new-0.svg"))
            .andExpect(jsonPath("$.images[1].url").value("/images/new-1.svg"));

        // 4. PATCH active=false 2 lần (idempotent) cho variant 2
        for (int i = 0; i < 2; i++) {
            mvc.perform(withAdminJwtAndCsrf(patch("/api/v1/admin/variants/" + v2Id + "/active")
                    .contentType(MediaType.APPLICATION_JSON).content("{\"active\":false}")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
        }

        // 5. GET public (KHÔNG TOKEN) chỉ còn variant 1 và không lộ onHand/temporaryQty/confirmedQty
        mvc.perform(get("/api/v1/products/" + slug))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.variants.length()").value(1))
            .andExpect(jsonPath("$.variants[0].sku").value(sku1))
            .andExpect(jsonPath("$.variants[0].availableQty").value(0))
            .andExpect(jsonPath("$.variants[0].onHand").doesNotExist())
            .andExpect(jsonPath("$.variants[0].temporaryQty").doesNotExist())
            .andExpect(jsonPath("$.variants[0].confirmedQty").doesNotExist());

        // 6. GET admin vẫn thấy đủ 2 variant kèm 4 cột kho
        mvc.perform(get("/api/v1/admin/products/" + productId)
                .header("Authorization", "Bearer " + access(admin)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.variants.length()").value(2))
            .andExpect(jsonPath("$.variants[0].onHand").exists())
            .andExpect(jsonPath("$.variants[1].active").value(false));

        // 7. Insert lịch sử IMPORT cho variant 1 -> đổi giá trả 200, đổi ramGb trả 409
        db.update(
            "INSERT INTO stock_movements(variant_id, kind, delta, supplier_id, reference_code, unit_cost, actor_id) VALUES (?, 'IMPORT', 3, ?, ?, 15000000, ?)",
            v1Id, supplierId, "REFAPI-" + suffix, adminId
        );

        mvc.perform(withAdminJwtAndCsrf(put("/api/v1/admin/variants/" + v1Id)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "sku": "%s", "cpuId": %d, "ramGb": 16, "ssdGb": 512, "gpuId": %d,
                      "color": "  bạc ", "listPrice": 17200000, "salePrice": 16500000,
                      "warrantyMonths": 24, "active": true
                    }
                    """.formatted(sku1, cpuId, gpuId))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.effectivePrice").value(16_500_000))
            .andExpect(jsonPath("$.onHand").value(3));

        mvc.perform(withAdminJwtAndCsrf(put("/api/v1/admin/variants/" + v1Id)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "sku": "%s", "cpuId": %d, "ramGb": 32, "ssdGb": 512, "gpuId": %d,
                      "color": "Bạc", "listPrice": 17200000, "salePrice": 16500000,
                      "warrantyMonths": 24, "active": true
                    }
                    """.formatted(sku1, cpuId, gpuId))))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("VARIANT_LOCKED_BY_HISTORY"));

        // 8. Gọi trực tiếp getVariantForOrder
        VariantSnapshot snapshot = catalogService.getVariantForOrder(v1Id);
        assertThat(snapshot.sku()).isEqualTo(sku1);
        assertThat(snapshot.effectivePrice()).isEqualTo(16_500_000L);
        assertThat(snapshot.warrantyMonths()).isEqualTo(24);
        assertThat(snapshot.productActive()).isTrue();
        assertThat(snapshot.variantActive()).isTrue();
        assertThat(snapshot.configuration()).contains("16 GB RAM").contains("512 GB SSD");
    }

    @Test
    void setVariantActivePreservesConcurrentPriceUpdate() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        Long brandId = db.queryForObject("INSERT INTO brands(name) VALUES (?) RETURNING id", Long.class, "BrandLU-" + suffix);
        Long cpuId = db.queryForObject("INSERT INTO cpus(brand, series, model) VALUES ('Intel','Core i5',?) RETURNING id", Long.class, "CpuLU-" + suffix);
        Long gpuId = db.queryForObject("INSERT INTO gpus(brand, model, type) VALUES ('Intel',?,'INTEGRATED') RETURNING id", Long.class, "GpuLU-" + suffix);
        Long productId = db.queryForObject(
            "INSERT INTO products(brand_id, name, slug, description, screen, weight_grams, active) VALUES (?, ?, ?, '', '15.6 FHD', 1400, true) RETURNING id",
            Long.class, brandId, "ProdLU-" + suffix, "prodlu-" + suffix.toLowerCase());
        Long variantId = db.queryForObject(
            "INSERT INTO product_variants(product_id, sku, cpu_id, ram_gb, ssd_gb, gpu_id, color, list_price, warranty_months, active) VALUES (?, ?, ?, 16, 512, ?, 'Bạc', 24900000, 12, true) RETURNING id",
            Long.class, productId, "VLU-" + suffix, cpuId, gpuId);

        TransactionTemplate tx = new TransactionTemplate(txManager);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        CompletableFuture<Integer> pidA = new CompletableFuture<>();
        CompletableFuture<Integer> pidB = new CompletableFuture<>();
        CountDownLatch aUpdated = new CountDownLatch(1);
        CountDownLatch releaseA = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);

        try {
            Future<?> threadA = pool.submit(() -> tx.executeWithoutResult(st -> {
                db.execute("SET LOCAL lock_timeout = '10s'");
                pidA.complete(db.queryForObject("SELECT pg_backend_pid()", Integer.class));
                db.update("UPDATE product_variants SET list_price = 25000000 WHERE id = ?", variantId);
                aUpdated.countDown();
                try {
                    assertThat(releaseA.await(10, TimeUnit.SECONDS)).isTrue();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new RuntimeException(e);
                }
            }));

            assertThat(aUpdated.await(5, TimeUnit.SECONDS)).isTrue();

            Future<?> threadB = pool.submit(() -> tx.executeWithoutResult(st -> {
                db.execute("SET LOCAL lock_timeout = '10s'");
                pidB.complete(db.queryForObject("SELECT pg_backend_pid()", Integer.class));
                catalogService.setVariantActive(variantId, false);
            }));

            int a = pidA.get(5, TimeUnit.SECONDS);
            int b = pidB.get(5, TimeUnit.SECONDS);
            long deadline = System.currentTimeMillis() + 3000;
            boolean blockedByA = false;
            while (System.currentTimeMillis() < deadline) {
                if (Boolean.TRUE.equals(db.queryForObject("SELECT ? = ANY(pg_blocking_pids(?))", Boolean.class, a, b))) {
                    blockedByA = true;
                    break;
                }
                Thread.sleep(20);
            }
            assertThat(blockedByA).as("setVariantActive (B) phải chờ giao dịch A giữ khóa dòng SKU").isTrue();

            releaseA.countDown();
            threadA.get(10, TimeUnit.SECONDS);
            threadB.get(10, TimeUnit.SECONDS);
        } finally {
            releaseA.countDown();
            pool.shutdownNow();
        }

        var row = db.queryForMap("SELECT active, list_price FROM product_variants WHERE id = ?", variantId);
        assertThat(row.get("active")).isEqualTo(false);
        assertThat(((Number) row.get("list_price")).longValue()).isEqualTo(25_000_000L);
    }
}
