package com.laptopstore.inventory;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.laptopstore.common.AppException;
import com.laptopstore.inventory.dto.ImportBatchLineRequest;
import com.laptopstore.inventory.dto.ImportStockBatchRequest;
import com.laptopstore.inventory.dto.ImportStockBatchResponse;
import com.laptopstore.inventory.dto.ReturnStockLine;
import com.laptopstore.inventory.service.InventoryService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Kiểm thử tích hợp thật + 4 ca đồng thời trên PostgreSQL 17 (KHÔNG gắn @Transactional).
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "IT_DB_URL", matches = ".+")
@TestPropertySource(properties = {
    "spring.datasource.url=${IT_DB_URL}",
    "spring.datasource.username=${IT_DB_USERNAME}",
    "spring.datasource.password=${IT_DB_PASSWORD}"
})
class InventoryPostgresTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired JdbcTemplate jdbc;
    @Autowired InventoryService inventoryService;
    @Autowired PlatformTransactionManager txManager;

    private record Fixture(String suffix, Long adminId, String adminEmail, Long buyer1Id, Long buyer2Id,
                           Long supplierId, Long v1Id, String sku1, Long v2Id, String sku2) {}

    private Fixture createFixture(boolean v1Active) {
        String s = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        String sl = s.toLowerCase();
        String adminEmail = "inv-admin-" + sl + "@example.test";
        Long adminId = jdbc.queryForObject(
            "INSERT INTO users(email, password_hash, full_name, role) VALUES (?, 'h', 'Admin Inv', 'ADMIN') RETURNING id",
            Long.class, adminEmail);
        Long buyer1 = jdbc.queryForObject(
            "INSERT INTO users(email, password_hash, full_name, role) VALUES (?, 'h', 'Buyer 1', 'CUSTOMER') RETURNING id",
            Long.class, "inv-b1-" + sl + "@example.test");
        Long buyer2 = jdbc.queryForObject(
            "INSERT INTO users(email, password_hash, full_name, role) VALUES (?, 'h', 'Buyer 2', 'CUSTOMER') RETURNING id",
            Long.class, "inv-b2-" + sl + "@example.test");
        Long brandId = jdbc.queryForObject("INSERT INTO brands(name) VALUES (?) RETURNING id", Long.class, "BrandI-" + s);
        Long cpuId = jdbc.queryForObject("INSERT INTO cpus(brand, series, model) VALUES ('Intel','Core i5',?) RETURNING id", Long.class, "CpuI-" + s);
        Long gpuId = jdbc.queryForObject("INSERT INTO gpus(brand, model, type) VALUES ('Intel',?,'INTEGRATED') RETURNING id", Long.class, "GpuI-" + s);
        Long productId = jdbc.queryForObject(
            "INSERT INTO products(brand_id, name, slug, description, screen, weight_grams, active) VALUES (?, ?, ?, '', '15.6 FHD', 1400, true) RETURNING id",
            Long.class, brandId, "ProdI-" + s, "prodi-" + sl);
        String sku1 = "IV1-" + s;
        String sku2 = "IV2-" + s;
        Long v1Id = jdbc.queryForObject(
            "INSERT INTO product_variants(product_id, sku, cpu_id, ram_gb, ssd_gb, gpu_id, color, list_price, warranty_months, active) VALUES (?, ?, ?, 16, 512, ?, 'Bạc', 17000000, 12, ?) RETURNING id",
            Long.class, productId, sku1, cpuId, gpuId, v1Active);
        Long v2Id = jdbc.queryForObject(
            "INSERT INTO product_variants(product_id, sku, cpu_id, ram_gb, ssd_gb, gpu_id, color, list_price, warranty_months, active) VALUES (?, ?, ?, 32, 512, ?, 'Bạc', 18000000, 12, true) RETURNING id",
            Long.class, productId, sku2, cpuId, gpuId);
        Long supplierId = jdbc.queryForObject(
            "INSERT INTO suppliers(code, name, phone, active) VALUES (?, ?, '0901234567', true) RETURNING id",
            Long.class, "SUPI-" + s, "Supplier " + s);
        return new Fixture(s, adminId, adminEmail, buyer1, buyer2, supplierId, v1Id, sku1, v2Id, sku2);
    }

    private TransactionTemplate readCommittedTx() {
        TransactionTemplate tt = new TransactionTemplate(txManager);
        tt.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        return tt;
    }

    private OffsetDateTime nextOpenQrTime() {
        ZoneId vn = ZoneId.of("Asia/Ho_Chi_Minh");
        return LocalDate.now(vn).plusDays(1).atTime(LocalTime.of(9, 0)).atZone(vn).toOffsetDateTime();
    }

    private Long insertConfirmedOrder(Long buyerId, String code, Long variantId, String sku, int qty) {
        Long orderId = jdbc.queryForObject(
            """
            INSERT INTO orders(order_code, user_id, request_key, recipient, phone, shipping_address, payment_method, subtotal, status)
            VALUES (?, ?, gen_random_uuid(), 'Khách', '0900000000', 'TP.HCM', 'COD', ?, 'CONFIRMED') RETURNING id
            """,
            Long.class, code, buyerId, 17_000_000L * qty);
        jdbc.update(
            """
            INSERT INTO order_items(order_id, variant_id, product_name, sku, configuration, warranty_months, unit_price, quantity)
            VALUES (?, ?, 'Laptop Test', ?, 'i5 / 16 / 512', 12, 17000000, ?)
            """,
            orderId, variantId, sku, qty);
        return orderId;
    }

    @Test
    void supplierCrudAndIdempotentActive() throws Exception {
        Fixture f = createFixture(true);
        String newCode = "ncc-" + f.suffix().toLowerCase();

        MvcResult created = mvc.perform(post("/api/v1/admin/suppliers")
                .with(user(f.adminEmail()).roles("ADMIN"))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"code":"%s","name":"NCC Moi","phone":"0909998887","email":"ncc@test.vn","address":"HCM","active":true}
                    """.formatted(newCode)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.code").value(newCode.toUpperCase()))
            .andReturn();
        long supId = objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asLong();

        for (int i = 0; i < 2; i++) {
            mvc.perform(patch("/api/v1/admin/suppliers/" + supId + "/active")
                    .with(user(f.adminEmail()).roles("ADMIN"))
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"active\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
        }

        mvc.perform(get("/api/v1/admin/suppliers").with(user(f.adminEmail()).roles("ADMIN")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[?(@.id == " + supId + ")].active").value(false));
    }

    @Test
    void importReplayAfterSupplierDeactivatedAndConflictOnDifferentNote() throws Exception {
        Fixture f = createFixture(true);
        String refCode = "lo-" + f.suffix().toLowerCase();

        String body1 = """
            {
              "supplierId": %d,
              "referenceCode": " %s ",
              "note": "Lô đợt 1",
              "lines": [
                {"variantId": %d, "quantity": 2, "unitCost": 15000000},
                {"variantId": %d, "quantity": 1, "unitCost": 16000000}
              ]
            }
            """.formatted(f.supplierId(), refCode, f.v1Id(), f.v2Id());

        mvc.perform(post("/api/v1/admin/inventory/imports")
                .with(user(f.adminEmail()).roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body1))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.replayed").value(false))
            .andExpect(jsonPath("$.movements.length()").value(2));

        // Tắt nhà cung cấp -> replay đổi thứ tự dòng cùng note vẫn phải trả 200
        mvc.perform(patch("/api/v1/admin/suppliers/" + f.supplierId() + "/active")
                .with(user(f.adminEmail()).roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"active\":false}"))
            .andExpect(status().isOk());

        String bodyReplay = """
            {
              "supplierId": %d,
              "referenceCode": "%s",
              "note": "  Lô đợt 1  ",
              "lines": [
                {"variantId": %d, "quantity": 1, "unitCost": 16000000},
                {"variantId": %d, "quantity": 2, "unitCost": 15000000}
              ]
            }
            """.formatted(f.supplierId(), refCode.toUpperCase(), f.v2Id(), f.v1Id());

        mvc.perform(post("/api/v1/admin/inventory/imports")
                .with(user(f.adminEmail()).roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(bodyReplay))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.replayed").value(true))
            .andExpect(jsonPath("$.movements.length()").value(2));

        // Khác note -> 409 BATCH_CODE_CONFLICT
        String bodyDiffNote = bodyReplay.replace("Lô đợt 1", "Khác note");
        mvc.perform(post("/api/v1/admin/inventory/imports")
                .with(user(f.adminEmail()).roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(bodyDiffNote))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("BATCH_CODE_CONFLICT"));

        // Lọc movements với referenceCode chữ thường có khoảng trắng
        mvc.perform(get("/api/v1/admin/inventory/movements")
                .with(user(f.adminEmail()).roles("ADMIN"))
                .param("referenceCode", " " + refCode + " ")
                .param("kind", "IMPORT"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void adjustStockAllowsPositiveWhenShortBlocksNegativeBelowHeldAndWorksOnInactive() throws Exception {
        Fixture f = createFixture(false); // v1 inactive, onHand = 0

        // Dựng đơn CONFIRMED bằng SQL để onHand (0) < totalHeld (2)
        insertConfirmedOrder(f.buyer1Id(), "CF-" + f.suffix(), f.v1Id(), f.sku1(), 2);

        // Giảm xuống âm dưới mức giữ -> 409 BELOW_HELD_STOCK
        mvc.perform(post("/api/v1/admin/inventory/adjustments")
                .with(user(f.adminEmail()).roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"variantId":%d,"delta":-1,"reason":"Kiểm kê âm"}
                    """.formatted(f.v1Id())))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("BELOW_HELD_STOCK"));

        // Tăng thêm +1 khi đang thiếu (onHand 0 -> 1 vẫn < 2) vẫn phải THÀNH CÔNG trên variant inactive!
        mvc.perform(post("/api/v1/admin/inventory/adjustments")
                .with(user(f.adminEmail()).roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"variantId":%d,"delta":1,"reason":"Bù kiểm kê thiếu"}
                    """.formatted(f.v1Id())))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.delta").value(1));
    }

    @Test
    void exportAndReturnStockRespectOrderItemsOnHandAndStatus() {
        Fixture f = createFixture(true);
        TransactionTemplate tx = readCommittedTx();

        Long orderId = insertConfirmedOrder(f.buyer1Id(), "EX-" + f.suffix(), f.v1Id(), f.sku1(), 2);

        // Chưa nhập kho -> export bị 409 INSUFFICIENT_ON_HAND
        assertThatThrownBy(() -> tx.executeWithoutResult(st ->
            inventoryService.exportStock(orderId, Map.of(f.v1Id(), 2), f.adminId())))
            .isInstanceOf(AppException.class)
            .extracting(e -> ((AppException) e).getCode())
            .isEqualTo("INSUFFICIENT_ON_HAND");

        // Nhập 2 máy
        inventoryService.importStockBatch(f.adminId(), new ImportStockBatchRequest(
            f.supplierId(), "EXREF-" + f.suffix(),
            List.of(new ImportBatchLineRequest(f.v1Id(), 2, 15_000_000L)), null));

        // Đơn đang PENDING -> 409 ORDER_NOT_CONFIRMED
        Long pendingOrder = jdbc.queryForObject(
            "INSERT INTO orders(order_code, user_id, request_key, recipient, phone, shipping_address, payment_method, subtotal, status) VALUES (?, ?, gen_random_uuid(), 'K', '0', 'HCM', 'COD', 17000000, 'PENDING') RETURNING id",
            Long.class, "PN-" + f.suffix(), f.buyer2Id());
        jdbc.update("INSERT INTO order_items(order_id, variant_id, product_name, sku, configuration, warranty_months, unit_price, quantity) VALUES (?, ?, 'L', ?, 'c', 12, 17000000, 1)",
            pendingOrder, f.v1Id(), f.sku1());

        assertThatThrownBy(() -> tx.executeWithoutResult(st ->
            inventoryService.exportStock(pendingOrder, Map.of(f.v1Id(), 1), f.adminId())))
            .isInstanceOf(AppException.class)
            .extracting(e -> ((AppException) e).getCode())
            .isEqualTo("ORDER_NOT_CONFIRMED");

        // Export đúng + đổi trạng thái sang SHIPPING trong cùng transaction
        tx.executeWithoutResult(st -> {
            inventoryService.lockVariants(List.of(f.v1Id()));
            inventoryService.exportStock(orderId, Map.of(f.v1Id(), 2), f.adminId());
            jdbc.update("UPDATE orders SET status = 'SHIPPING' WHERE id = ?", orderId);
        });

        // Xuất lặp -> 409 EXPORT_ALREADY_RECORDED (không bị nhầm sang ORDER_NOT_CONFIRMED)
        assertThatThrownBy(() -> tx.executeWithoutResult(st ->
            inventoryService.exportStock(orderId, Map.of(f.v1Id(), 2), f.adminId())))
            .isInstanceOf(AppException.class)
            .extracting(e -> ((AppException) e).getCode())
            .isEqualTo("EXPORT_ALREADY_RECORDED");

        // Hoàn 1 đạt + 1 lỗi hợp lệ
        tx.executeWithoutResult(st ->
            inventoryService.returnStock(orderId, List.of(new ReturnStockLine(f.v1Id(), 1, 1, "Một máy móp")), f.adminId()));

        Long avail = jdbc.queryForObject("SELECT available_qty FROM sku_inventory WHERE variant_id = ?", Long.class, f.v1Id());
        assertThat(avail).isEqualTo(1L);

        // Hoàn lần 2 -> 409 RETURN_ALREADY_RECORDED
        assertThatThrownBy(() -> tx.executeWithoutResult(st ->
            inventoryService.returnStock(orderId, List.of(new ReturnStockLine(f.v1Id(), 1, 0, null)), f.adminId())))
            .isInstanceOf(AppException.class)
            .extracting(e -> ((AppException) e).getCode())
            .isEqualTo("RETURN_ALREADY_RECORDED");
    }

    @Test
    void concurrentLastUnitRaceAllowsOnlyOneQrHold() throws Exception {
        Fixture f = createFixture(true);
        inventoryService.importStockBatch(f.adminId(), new ImportStockBatchRequest(
            f.supplierId(), "RACE-" + f.suffix(),
            List.of(new ImportBatchLineRequest(f.v1Id(), 1, 15_000_000L)), null));

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        AtomicInteger wins = new AtomicInteger();
        AtomicInteger conflicts = new AtomicInteger();
        OffsetDateTime at = nextOpenQrTime();

        try {
            Future<?> f1 = pool.submit(() -> runQrRace(f.buyer1Id(), "QR1-" + f.suffix(), "TR1" + f.suffix(), f.v1Id(), f.sku1(), at, ready, go, wins, conflicts));
            Future<?> f2 = pool.submit(() -> runQrRace(f.buyer2Id(), "QR2-" + f.suffix(), "TR2" + f.suffix(), f.v1Id(), f.sku1(), at, ready, go, wins, conflicts));
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            go.countDown();
            f1.get(10, TimeUnit.SECONDS);
            f2.get(10, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }

        assertThat(wins.get()).isEqualTo(1);
        assertThat(conflicts.get()).isEqualTo(1);
    }

    private void runQrRace(Long buyerId, String code, String trCode, Long variantId, String sku, OffsetDateTime at,
                           CountDownLatch ready, CountDownLatch go, AtomicInteger wins, AtomicInteger conflicts) {
        ready.countDown();
        try {
            go.await(5, TimeUnit.SECONDS);
            readCommittedTx().executeWithoutResult(st -> {
                inventoryService.requireStock(Map.of(variantId, 1));
                Long orderId = jdbc.queryForObject(
                    """
                    INSERT INTO orders(order_code, user_id, request_key, recipient, phone, shipping_address,
                        payment_method, subtotal, transfer_code, created_at, pay_by, hold_until)
                    VALUES (?, ?, gen_random_uuid(), 'Khách', '090', 'HCM', 'QR', 17000000, ?, ?, ?, ?) RETURNING id
                    """,
                    Long.class, code, buyerId, trCode, at, at.plusMinutes(15), at.plusMinutes(30));
                jdbc.update(
                    "INSERT INTO order_items(order_id, variant_id, product_name, sku, configuration, warranty_months, unit_price, quantity) VALUES (?, ?, 'L', ?, 'c', 12, 17000000, 1)",
                    orderId, variantId, sku);
            });
            wins.incrementAndGet();
        } catch (AppException ex) {
            if ("STOCK_UNAVAILABLE".equals(ex.getCode())) {
                conflicts.incrementAndGet();
            } else {
                throw ex;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException(e);
        }
    }

    @Test
    void concurrentImportDifferentSkuSetsProducesOneSuccessAndOneConflict() throws Exception {
        Fixture f = createFixture(true);
        String ref = "CDIF-" + f.suffix();
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        AtomicInteger ok = new AtomicInteger();
        AtomicInteger conflict = new AtomicInteger();

        try {
            Future<?> f1 = pool.submit(() -> runImport(f.adminId(), new ImportStockBatchRequest(
                f.supplierId(), ref, List.of(new ImportBatchLineRequest(f.v1Id(), 1, 15_000_000L)), null), ready, go, ok, new AtomicInteger(), conflict));
            Future<?> f2 = pool.submit(() -> runImport(f.adminId(), new ImportStockBatchRequest(
                f.supplierId(), ref, List.of(new ImportBatchLineRequest(f.v2Id(), 1, 16_000_000L)), null), ready, go, ok, new AtomicInteger(), conflict));
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            go.countDown();
            f1.get(10, TimeUnit.SECONDS);
            f2.get(10, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }

        assertThat(ok.get()).isEqualTo(1);
        assertThat(conflict.get()).isEqualTo(1);
    }

    @Test
    void concurrentIdenticalImportsReturnOneCreatedAndOneReplay() throws Exception {
        Fixture f = createFixture(true);
        String ref = "CSAME-" + f.suffix();
        ImportStockBatchRequest req = new ImportStockBatchRequest(
            f.supplierId(), ref, List.of(new ImportBatchLineRequest(f.v1Id(), 2, 15_000_000L)), "same");
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        AtomicInteger created = new AtomicInteger();
        AtomicInteger replayed = new AtomicInteger();

        try {
            Future<?> f1 = pool.submit(() -> runImport(f.adminId(), req, ready, go, created, replayed, new AtomicInteger()));
            Future<?> f2 = pool.submit(() -> runImport(f.adminId(), req, ready, go, created, replayed, new AtomicInteger()));
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            go.countDown();
            f1.get(10, TimeUnit.SECONDS);
            f2.get(10, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }

        assertThat(created.get()).isEqualTo(1);
        assertThat(replayed.get()).isEqualTo(1);
        Integer count = jdbc.queryForObject("SELECT count(*) FROM stock_movements WHERE reference_code = ?", Integer.class, ref);
        assertThat(count).isEqualTo(1);
    }

    private void runImport(Long adminId, ImportStockBatchRequest req, CountDownLatch ready, CountDownLatch go,
                           AtomicInteger created, AtomicInteger replayed, AtomicInteger conflict) {
        ready.countDown();
        try {
            go.await(5, TimeUnit.SECONDS);
            ImportStockBatchResponse res = inventoryService.importStockBatch(adminId, req);
            if (res.replayed()) {
                replayed.incrementAndGet();
            } else {
                created.incrementAndGet();
            }
        } catch (AppException ex) {
            if ("BATCH_CODE_CONFLICT".equals(ex.getCode())) {
                conflict.incrementAndGet();
            } else {
                throw ex;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException(e);
        }
    }

    @Test
    void concurrentExportSameOrderWithStatusTransitionReturnsOneSuccessAndOneAlreadyRecorded() throws Exception {
        Fixture f = createFixture(true);
        inventoryService.importStockBatch(f.adminId(), new ImportStockBatchRequest(
            f.supplierId(), "CEXP-" + f.suffix(),
            List.of(new ImportBatchLineRequest(f.v1Id(), 2, 15_000_000L)), null));
        Long orderId = insertConfirmedOrder(f.buyer1Id(), "CE-" + f.suffix(), f.v1Id(), f.sku1(), 2);

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        AtomicInteger wins = new AtomicInteger();
        AtomicInteger alreadyExported = new AtomicInteger();

        try {
            Runnable task = () -> {
                ready.countDown();
                try {
                    go.await(5, TimeUnit.SECONDS);
                    readCommittedTx().executeWithoutResult(st -> {
                        inventoryService.exportStock(orderId, Map.of(f.v1Id(), 2), f.adminId());
                        jdbc.update("UPDATE orders SET status = 'SHIPPING' WHERE id = ?", orderId);
                    });
                    wins.incrementAndGet();
                } catch (AppException ex) {
                    if ("EXPORT_ALREADY_RECORDED".equals(ex.getCode())) {
                        alreadyExported.incrementAndGet();
                    } else {
                        throw ex;
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new RuntimeException(e);
                }
            };
            Future<?> f1 = pool.submit(task);
            Future<?> f2 = pool.submit(task);
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            go.countDown();
            f1.get(10, TimeUnit.SECONDS);
            f2.get(10, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }

        assertThat(wins.get()).isEqualTo(1);
        assertThat(alreadyExported.get()).isEqualTo(1);
    }
}
