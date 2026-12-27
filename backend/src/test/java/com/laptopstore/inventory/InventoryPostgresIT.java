package com.laptopstore.inventory;

import com.laptopstore.auth.SessionHttpTestSupport;
import com.laptopstore.common.exception.AppException;
import com.laptopstore.inventory.dto.ImportBatchLineRequest;
import com.laptopstore.inventory.dto.ImportStockBatchRequest;
import com.laptopstore.inventory.dto.ImportStockBatchResponse;
import com.laptopstore.inventory.dto.ReturnStockLine;
import com.laptopstore.inventory.service.InventoryService;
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

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Kiểm thử tích hợp thật với JWT/CSRF + các ca đồng thời trên PostgreSQL 17 (KHÔNG gắn @Transactional).
 */
class InventoryPostgresIT extends SessionHttpTestSupport {

    @Autowired InventoryService inventoryService;
    @Autowired PlatformTransactionManager txManager;

    private MockHttpServletResponse customer;
    private MockHttpServletResponse admin;
    private long customerId;
    private long adminId;

    @BeforeEach
    void prepareAccounts() throws Exception {
        customer = signIn(true);
        customerId = body(customer).at("/user/id").asLong();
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

    private record Fixture(String suffix, Long adminId, Long buyer1Id, Long buyer2Id,
                           Long supplierId, Long v1Id, String sku1, Long v2Id, String sku2) {}

    private Fixture createFixture(boolean v1Active) {
        String s = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        String sl = s.toLowerCase();
        Long buyer2 = db.queryForObject(
            "INSERT INTO users(email, password_hash, full_name, role) VALUES (?, 'h', 'Buyer 2', 'CUSTOMER') RETURNING id",
            Long.class, "inv-b2-" + sl + "@example.test");
        Long brandId = db.queryForObject("INSERT INTO brands(name) VALUES (?) RETURNING id", Long.class, "BrandI-" + s);
        Long cpuId = db.queryForObject("INSERT INTO cpus(brand, series, model) VALUES ('Intel','Core i5',?) RETURNING id", Long.class, "CpuI-" + s);
        Long gpuId = db.queryForObject("INSERT INTO gpus(brand, model, type) VALUES ('Intel',?,'INTEGRATED') RETURNING id", Long.class, "GpuI-" + s);
        Long productId = db.queryForObject(
            "INSERT INTO products(brand_id, name, slug, description, screen, weight_grams, active) VALUES (?, ?, ?, '', '15.6 FHD', 1400, true) RETURNING id",
            Long.class, brandId, "ProdI-" + s, "prodi-" + sl);
        String sku1 = "IV1-" + s;
        String sku2 = "IV2-" + s;
        Long v1Id = db.queryForObject(
            "INSERT INTO product_variants(product_id, sku, cpu_id, ram_gb, ssd_gb, gpu_id, color, list_price, warranty_months, active) VALUES (?, ?, ?, 16, 512, ?, 'Bạc', 17000000, 12, ?) RETURNING id",
            Long.class, productId, sku1, cpuId, gpuId, v1Active);
        Long v2Id = db.queryForObject(
            "INSERT INTO product_variants(product_id, sku, cpu_id, ram_gb, ssd_gb, gpu_id, color, list_price, warranty_months, active) VALUES (?, ?, ?, 32, 512, ?, 'Bạc', 18000000, 12, true) RETURNING id",
            Long.class, productId, sku2, cpuId, gpuId);
        Long supplierId = db.queryForObject(
            "INSERT INTO suppliers(code, name, phone, active) VALUES (?, ?, '0901234567', true) RETURNING id",
            Long.class, "SUPI-" + s, "Supplier " + s);
        return new Fixture(s, adminId, customerId, buyer2, supplierId, v1Id, sku1, v2Id, sku2);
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

    private Long insertOrderWithItems(Long buyerId, String code, String status, Map<Long, String> skuByVariant, Map<Long, Integer> qtyByVariant) {
        long subtotal = qtyByVariant.values().stream().mapToLong(q -> 17_000_000L * q).sum();
        Long orderId = db.queryForObject(
            """
            INSERT INTO orders(order_code, user_id, request_key, recipient, phone, shipping_address, payment_method, subtotal, status)
            VALUES (?, ?, gen_random_uuid(), 'Khách', '0900000000', 'TP.HCM', 'COD', ?, ?) RETURNING id
            """,
            Long.class, code, buyerId, subtotal, status);
        for (Map.Entry<Long, Integer> entry : qtyByVariant.entrySet()) {
            db.update(
                """
                INSERT INTO order_items(order_id, variant_id, product_name, sku, configuration, warranty_months, unit_price, quantity)
                VALUES (?, ?, 'Laptop Test', ?, 'i5 / 16 / 512', 12, 17000000, ?)
                """,
                orderId, entry.getKey(), skuByVariant.get(entry.getKey()), entry.getValue());
        }
        return orderId;
    }

    private Long insertConfirmedOrder(Long buyerId, String code, Long variantId, String sku, int qty) {
        return insertOrderWithItems(buyerId, code, "CONFIRMED", Map.of(variantId, sku), Map.of(variantId, qty));
    }

    @Test
    void customerCannotWriteAdminMissingCsrfAndAdminWritesRecordJwtUserId() throws Exception {
        Fixture f = createFixture(true);
        String refCode = "AUTH-" + f.suffix();
        String importJson = """
            {"supplierId":%d,"referenceCode":"%s","lines":[{"variantId":%d,"quantity":2,"unitCost":15000000}]}
            """.formatted(f.supplierId(), refCode, f.v1Id());

        // CUSTOMER + CSRF -> 403 ACCESS_DENIED, không ghi kho
        mvc.perform(withCustomerJwtAndCsrf(post("/api/v1/admin/inventory/imports")
                .contentType(MediaType.APPLICATION_JSON).content(importJson)))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        assertThat(db.queryForObject("SELECT count(*) FROM stock_movements WHERE reference_code = ?", Integer.class, refCode))
            .isZero();

        // ADMIN thiếu CSRF -> 403 CSRF_INVALID
        mvc.perform(post("/api/v1/admin/inventory/imports")
                .header("Authorization", "Bearer " + access(admin))
                .contentType(MediaType.APPLICATION_JSON).content(importJson))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("CSRF_INVALID"));

        // ADMIN thật + CSRF -> 201 và actor_id == adminId
        mvc.perform(withAdminJwtAndCsrf(post("/api/v1/admin/inventory/imports")
                .contentType(MediaType.APPLICATION_JSON).content(importJson)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.movements[0].actorId").value(adminId));

        Long storedActorId = db.queryForObject(
            "SELECT actor_id FROM stock_movements WHERE reference_code = ?", Long.class, refCode);
        assertThat(storedActorId).isEqualTo(adminId);

        // Kiểm kê cũng ghi đúng actor_id == adminId
        mvc.perform(withAdminJwtAndCsrf(post("/api/v1/admin/inventory/adjustments")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"variantId":%d,"delta":1,"reason":"Bổ sung kiểm kê"}
                    """.formatted(f.v1Id()))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.actorId").value(adminId));
    }

    @Test
    void supplierCrudAndIdempotentActive() throws Exception {
        Fixture f = createFixture(true);
        String newCode = "ncc-" + f.suffix().toLowerCase();

        MvcResult created = mvc.perform(withAdminJwtAndCsrf(post("/api/v1/admin/suppliers")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"code":"%s","name":"NCC Moi","phone":"0909998887","email":"ncc@test.vn","address":"HCM","active":true}
                    """.formatted(newCode))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.code").value(newCode.toUpperCase()))
            .andReturn();
        long supId = json.readTree(created.getResponse().getContentAsString()).get("id").asLong();

        for (int i = 0; i < 2; i++) {
            mvc.perform(withAdminJwtAndCsrf(patch("/api/v1/admin/suppliers/" + supId + "/active")
                    .contentType(MediaType.APPLICATION_JSON).content("{\"active\":false}")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
        }

        mvc.perform(get("/api/v1/admin/suppliers").header("Authorization", "Bearer " + access(admin)))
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

        mvc.perform(withAdminJwtAndCsrf(post("/api/v1/admin/inventory/imports")
                .contentType(MediaType.APPLICATION_JSON).content(body1)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.replayed").value(false))
            .andExpect(jsonPath("$.movements.length()").value(2));

        mvc.perform(withAdminJwtAndCsrf(patch("/api/v1/admin/suppliers/" + f.supplierId() + "/active")
                .contentType(MediaType.APPLICATION_JSON).content("{\"active\":false}")))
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

        mvc.perform(withAdminJwtAndCsrf(post("/api/v1/admin/inventory/imports")
                .contentType(MediaType.APPLICATION_JSON).content(bodyReplay)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.replayed").value(true))
            .andExpect(jsonPath("$.movements.length()").value(2));

        String bodyDiffNote = bodyReplay.replace("Lô đợt 1", "Khác note");
        mvc.perform(withAdminJwtAndCsrf(post("/api/v1/admin/inventory/imports")
                .contentType(MediaType.APPLICATION_JSON).content(bodyDiffNote)))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("BATCH_CODE_CONFLICT"));

        mvc.perform(get("/api/v1/admin/inventory/movements")
                .header("Authorization", "Bearer " + access(admin))
                .param("referenceCode", " " + refCode + " ")
                .param("kind", "IMPORT"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void adjustStockAllowsPositiveWhenShortBlocksNegativeBelowHeldAndWorksOnInactive() throws Exception {
        Fixture f = createFixture(false);
        insertConfirmedOrder(f.buyer1Id(), "CF-" + f.suffix(), f.v1Id(), f.sku1(), 2);

        mvc.perform(withAdminJwtAndCsrf(post("/api/v1/admin/inventory/adjustments")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"variantId":%d,"delta":-1,"reason":"Kiểm kê âm"}
                    """.formatted(f.v1Id()))))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("BELOW_HELD_STOCK"));

        mvc.perform(withAdminJwtAndCsrf(post("/api/v1/admin/inventory/adjustments")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"variantId":%d,"delta":1,"reason":"Bù kiểm kê thiếu"}
                    """.formatted(f.v1Id()))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.delta").value(1));
    }

    @Test
    void exportAndReturnStockRespectOrderItemsOnHandAndReturningStatus() {
        Fixture f = createFixture(true);
        TransactionTemplate tx = readCommittedTx();

        Long orderId = insertOrderWithItems(
            f.buyer1Id(), "EX-" + f.suffix(), "CONFIRMED",
            Map.of(f.v1Id(), f.sku1(), f.v2Id(), f.sku2()),
            Map.of(f.v1Id(), 2, f.v2Id(), 1));

        // Chưa nhập kho -> 409 INSUFFICIENT_ON_HAND
        assertThatThrownBy(() -> tx.executeWithoutResult(st ->
            inventoryService.exportStock(orderId, Map.of(f.v1Id(), 2, f.v2Id(), 1), f.adminId())))
            .isInstanceOf(AppException.class)
            .extracting(e -> ((AppException) e).errorCode().code())
            .isEqualTo("INSUFFICIENT_ON_HAND");

        // Nhập đủ hàng
        inventoryService.importStockBatch(f.adminId(), new ImportStockBatchRequest(
            f.supplierId(), "EXREF-" + f.suffix(),
            List.of(
                new ImportBatchLineRequest(f.v1Id(), 2, 15_000_000L),
                new ImportBatchLineRequest(f.v2Id(), 1, 16_000_000L)
            ), null));

        // Đơn đang PENDING -> 409 ORDER_NOT_CONFIRMED
        Long pendingOrder = insertOrderWithItems(
            f.buyer2Id(), "PN-" + f.suffix(), "PENDING", Map.of(f.v1Id(), f.sku1()), Map.of(f.v1Id(), 1));
        assertThatThrownBy(() -> tx.executeWithoutResult(st ->
            inventoryService.exportStock(pendingOrder, Map.of(f.v1Id(), 1), f.adminId())))
            .isInstanceOf(AppException.class)
            .extracting(e -> ((AppException) e).errorCode().code())
            .isEqualTo("ORDER_NOT_CONFIRMED");

        // Export đúng + đổi sang SHIPPING
        tx.executeWithoutResult(st -> {
            inventoryService.exportStock(orderId, Map.of(f.v1Id(), 2, f.v2Id(), 1), f.adminId());
            db.update("UPDATE orders SET status = 'SHIPPING' WHERE id = ?", orderId);
        });

        // Xuất lặp -> 409 EXPORT_ALREADY_RECORDED
        assertThatThrownBy(() -> tx.executeWithoutResult(st ->
            inventoryService.exportStock(orderId, Map.of(f.v1Id(), 2, f.v2Id(), 1), f.adminId())))
            .isInstanceOf(AppException.class)
            .extracting(e -> ((AppException) e).errorCode().code())
            .isEqualTo("EXPORT_ALREADY_RECORDED");

        // Hoàn khi đơn đang SHIPPING (chưa RETURNING) -> 409 ORDER_NOT_RETURNING
        assertThatThrownBy(() -> tx.executeWithoutResult(st ->
            inventoryService.returnStock(orderId, List.of(
                new ReturnStockLine(f.v1Id(), 1, 1, "Móp"),
                new ReturnStockLine(f.v2Id(), 1, 0, null)), f.adminId())))
            .isInstanceOf(AppException.class)
            .extracting(e -> ((AppException) e).errorCode().code())
            .isEqualTo("ORDER_NOT_RETURNING");

        // Chuyển đơn sang RETURNING
        db.update("UPDATE orders SET status = 'RETURNING' WHERE id = ?", orderId);

        // goodQty âm (-1, 3 -> tổng vẫn bằng 2) -> 400 INVALID_RETURN_REQUEST
        assertThatThrownBy(() -> tx.executeWithoutResult(st ->
            inventoryService.returnStock(orderId, List.of(
                new ReturnStockLine(f.v1Id(), -1, 3, "Sai"),
                new ReturnStockLine(f.v2Id(), 1, 0, null)), f.adminId())))
            .isInstanceOf(AppException.class)
            .extracting(e -> ((AppException) e).errorCode().code())
            .isEqualTo("INVALID_RETURN_REQUEST");

        // Trùng variantId -> 400 INVALID_RETURN_REQUEST
        assertThatThrownBy(() -> tx.executeWithoutResult(st ->
            inventoryService.returnStock(orderId, List.of(
                new ReturnStockLine(f.v1Id(), 1, 0, null),
                new ReturnStockLine(f.v1Id(), 1, 0, null)), f.adminId())))
            .isInstanceOf(AppException.class)
            .extracting(e -> ((AppException) e).errorCode().code())
            .isEqualTo("INVALID_RETURN_REQUEST");

        // Thiếu dòng v2 -> 400 RETURN_ORDER_ITEMS_MISMATCH (0 dòng ghi)
        assertThatThrownBy(() -> tx.executeWithoutResult(st ->
            inventoryService.returnStock(orderId, List.of(
                new ReturnStockLine(f.v1Id(), 2, 0, null)), f.adminId())))
            .isInstanceOf(AppException.class)
            .extracting(e -> ((AppException) e).errorCode().code())
            .isEqualTo("RETURN_ORDER_ITEMS_MISMATCH");

        // Trả thiếu số lượng ở v1 (1 < 2) -> 400 RETURN_QUANTITY_MISMATCH (0 dòng ghi)
        assertThatThrownBy(() -> tx.executeWithoutResult(st ->
            inventoryService.returnStock(orderId, List.of(
                new ReturnStockLine(f.v1Id(), 1, 0, null),
                new ReturnStockLine(f.v2Id(), 1, 0, null)), f.adminId())))
            .isInstanceOf(AppException.class)
            .extracting(e -> ((AppException) e).errorCode().code())
            .isEqualTo("RETURN_QUANTITY_MISMATCH");

        assertThat(db.queryForObject("SELECT count(*) FROM stock_movements WHERE order_id = ? AND kind = 'RETURN'",
            Integer.class, orderId)).isZero();

        // Hoàn đủ: v1 có 1 đạt + 1 lỗi, v2 hỏng toàn bộ (goodQty = 0, damagedQty = 1)
        tx.executeWithoutResult(st -> {
            inventoryService.returnStock(orderId, List.of(
                new ReturnStockLine(f.v1Id(), 1, 1, "Một máy móp"),
                new ReturnStockLine(f.v2Id(), 0, 1, "Vỡ màn hình")), f.adminId());
            db.update("UPDATE orders SET status = 'RETURNED' WHERE id = ?", orderId);
        });

        assertThat(db.queryForObject("SELECT available_qty FROM sku_inventory WHERE variant_id = ?", Long.class, f.v1Id()))
            .isEqualTo(1L);
        assertThat(db.queryForObject("SELECT available_qty FROM sku_inventory WHERE variant_id = ?", Long.class, f.v2Id()))
            .isEqualTo(0L);

        // Retry sau khi đơn đã RETURNED -> vẫn trả 409 RETURN_ALREADY_RECORDED
        assertThatThrownBy(() -> tx.executeWithoutResult(st ->
            inventoryService.returnStock(orderId, List.of(
                new ReturnStockLine(f.v1Id(), 1, 1, "Một máy móp"),
                new ReturnStockLine(f.v2Id(), 0, 1, "Vỡ màn hình")), f.adminId())))
            .isInstanceOf(AppException.class)
            .extracting(e -> ((AppException) e).errorCode().code())
            .isEqualTo("RETURN_ALREADY_RECORDED");
    }

    @Test
    void concurrentOrderLockAndExportDoNotDeadlock() throws Exception {
        Fixture f = createFixture(true);
        inventoryService.importStockBatch(f.adminId(), new ImportStockBatchRequest(
            f.supplierId(), "DLK-" + f.suffix(),
            List.of(new ImportBatchLineRequest(f.v1Id(), 2, 15_000_000L)), null));
        Long orderId = insertConfirmedOrder(f.buyer1Id(), "DLK-" + f.suffix(), f.v1Id(), f.sku1(), 2);

        CompletableFuture<Integer> pidA = new CompletableFuture<>();
        CompletableFuture<Integer> pidB = new CompletableFuture<>();
        CountDownLatch aLockedOrder = new CountDownLatch(1);
        CountDownLatch releaseA = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);

        try {
            Future<?> threadA = pool.submit(() -> readCommittedTx().executeWithoutResult(st -> {
                db.execute("SET LOCAL lock_timeout = '5s'");
                pidA.complete(db.queryForObject("SELECT pg_backend_pid()", Integer.class));
                db.queryForObject("SELECT id FROM orders WHERE id = ? FOR UPDATE", Long.class, orderId);
                aLockedOrder.countDown();
                try {
                    assertThat(releaseA.await(5, TimeUnit.SECONDS)).isTrue();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new RuntimeException(e);
                }
                // Khóa giống TV4: orders đã giữ -> tiếp tục khóa product_variants tăng dần
                db.queryForObject("SELECT id FROM product_variants WHERE id = ? FOR UPDATE", Long.class, f.v1Id());
            }));

            assertThat(aLockedOrder.await(5, TimeUnit.SECONDS)).isTrue();

            Future<?> threadB = pool.submit(() -> readCommittedTx().executeWithoutResult(st -> {
                db.execute("SET LOCAL lock_timeout = '5s'");
                pidB.complete(db.queryForObject("SELECT pg_backend_pid()", Integer.class));
                inventoryService.exportStock(orderId, Map.of(f.v1Id(), 2), f.adminId());
            }));

            int a = pidA.get(5, TimeUnit.SECONDS);
            int b = pidB.get(5, TimeUnit.SECONDS);

            // Poll pg_blocking_pids tới khi xác nhận B đang chờ đúng A
            long deadline = System.currentTimeMillis() + 5000;
            boolean blockedByA = false;
            while (System.currentTimeMillis() < deadline) {
                Boolean waiting = db.queryForObject("SELECT ? = ANY(pg_blocking_pids(?))", Boolean.class, a, b);
                if (Boolean.TRUE.equals(waiting)) {
                    blockedByA = true;
                    break;
                }
                Thread.sleep(20);
            }
            assertThat(blockedByA).as("exportStock (B) phải chờ khóa orders của A, không tự khóa SKU trước").isTrue();

            releaseA.countDown();
            threadA.get(10, TimeUnit.SECONDS);
            threadB.get(10, TimeUnit.SECONDS);
        } finally {
            releaseA.countDown();
            pool.shutdownNow();
        }

        Integer exportCount = db.queryForObject(
            "SELECT count(*) FROM stock_movements WHERE order_id = ? AND kind = 'EXPORT'", Integer.class, orderId);
        assertThat(exportCount).isEqualTo(1);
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
                Long orderId = db.queryForObject(
                    """
                    INSERT INTO orders(order_code, user_id, request_key, recipient, phone, shipping_address,
                        payment_method, subtotal, transfer_code, created_at, pay_by, hold_until)
                    VALUES (?, ?, gen_random_uuid(), 'Khách', '090', 'HCM', 'QR', 17000000, ?, ?, ?, ?) RETURNING id
                    """,
                    Long.class, code, buyerId, trCode, at, at.plusMinutes(15), at.plusMinutes(30));
                db.update(
                    "INSERT INTO order_items(order_id, variant_id, product_name, sku, configuration, warranty_months, unit_price, quantity) VALUES (?, ?, 'L', ?, 'c', 12, 17000000, 1)",
                    orderId, variantId, sku);
            });
            wins.incrementAndGet();
        } catch (AppException ex) {
            if ("STOCK_UNAVAILABLE".equals(ex.errorCode().code())) {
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
        assertThat(db.queryForObject("SELECT count(*) FROM stock_movements WHERE reference_code = ?", Integer.class, ref))
            .isEqualTo(1);
    }

    private void runImport(Long actorId, ImportStockBatchRequest req, CountDownLatch ready, CountDownLatch go,
                           AtomicInteger created, AtomicInteger replayed, AtomicInteger conflict) {
        ready.countDown();
        try {
            go.await(5, TimeUnit.SECONDS);
            ImportStockBatchResponse res = inventoryService.importStockBatch(actorId, req);
            if (res.replayed()) {
                replayed.incrementAndGet();
            } else {
                created.incrementAndGet();
            }
        } catch (AppException ex) {
            if ("BATCH_CODE_CONFLICT".equals(ex.errorCode().code())) {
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
                        db.update("UPDATE orders SET status = 'SHIPPING' WHERE id = ?", orderId);
                    });
                    wins.incrementAndGet();
                } catch (AppException ex) {
                    if ("EXPORT_ALREADY_RECORDED".equals(ex.errorCode().code())) {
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

    @Test
    void concurrentReturnSameOrderReturnsOneSuccessAndOneAlreadyRecorded() throws Exception {
        Fixture f = createFixture(true);
        inventoryService.importStockBatch(f.adminId(), new ImportStockBatchRequest(
            f.supplierId(), "CRET-" + f.suffix(),
            List.of(new ImportBatchLineRequest(f.v1Id(), 2, 15_000_000L)), null));
        Long orderId = insertConfirmedOrder(f.buyer1Id(), "CR-" + f.suffix(), f.v1Id(), f.sku1(), 2);
        readCommittedTx().executeWithoutResult(st -> {
            inventoryService.exportStock(orderId, Map.of(f.v1Id(), 2), f.adminId());
            db.update("UPDATE orders SET status = 'RETURNING' WHERE id = ?", orderId);
        });

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        AtomicInteger wins = new AtomicInteger();
        AtomicInteger alreadyReturned = new AtomicInteger();

        try {
            Runnable task = () -> {
                ready.countDown();
                try {
                    go.await(5, TimeUnit.SECONDS);
                    readCommittedTx().executeWithoutResult(st -> {
                        inventoryService.returnStock(orderId, List.of(new ReturnStockLine(f.v1Id(), 2, 0, null)), f.adminId());
                        db.update("UPDATE orders SET status = 'RETURNED' WHERE id = ?", orderId);
                    });
                    wins.incrementAndGet();
                } catch (AppException ex) {
                    if ("RETURN_ALREADY_RECORDED".equals(ex.errorCode().code())) {
                        alreadyReturned.incrementAndGet();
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
        assertThat(alreadyReturned.get()).isEqualTo(1);
    }

    @Test
    void setSupplierActivePreservesConcurrentNameUpdate() throws Exception {
        Fixture f = createFixture(true);
        CompletableFuture<Integer> pidA = new CompletableFuture<>();
        CompletableFuture<Integer> pidB = new CompletableFuture<>();
        CountDownLatch aUpdated = new CountDownLatch(1);
        CountDownLatch releaseA = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);

        try {
            Future<?> threadA = pool.submit(() -> readCommittedTx().executeWithoutResult(st -> {
                db.execute("SET LOCAL lock_timeout = '10s'");
                pidA.complete(db.queryForObject("SELECT pg_backend_pid()", Integer.class));
                db.update("UPDATE suppliers SET name = 'Supplier TV5 Updated' WHERE id = ?", f.supplierId());
                aUpdated.countDown();
                try {
                    assertThat(releaseA.await(10, TimeUnit.SECONDS)).isTrue();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new RuntimeException(e);
                }
            }));

            assertThat(aUpdated.await(5, TimeUnit.SECONDS)).isTrue();

            Future<?> threadB = pool.submit(() -> readCommittedTx().executeWithoutResult(st -> {
                db.execute("SET LOCAL lock_timeout = '10s'");
                pidB.complete(db.queryForObject("SELECT pg_backend_pid()", Integer.class));
                inventoryService.setSupplierActive(f.supplierId(), false);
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
            assertThat(blockedByA).as("setSupplierActive (B) phải chờ giao dịch A giữ khóa dòng supplier").isTrue();

            releaseA.countDown();
            threadA.get(10, TimeUnit.SECONDS);
            threadB.get(10, TimeUnit.SECONDS);
        } finally {
            releaseA.countDown();
            pool.shutdownNow();
        }

        var row = db.queryForMap("SELECT active, name FROM suppliers WHERE id = ?", f.supplierId());
        assertThat(row.get("active")).isEqualTo(false);
        assertThat(row.get("name")).isEqualTo("Supplier TV5 Updated");
    }
}
