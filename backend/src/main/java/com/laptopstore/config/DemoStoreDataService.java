package com.laptopstore.config;

import com.laptopstore.inventory.dto.ImportBatchLineRequest;
import com.laptopstore.inventory.dto.ImportStockBatchRequest;
import com.laptopstore.inventory.service.InventoryService;
import com.laptopstore.voucher.dto.DiscountType;
import com.laptopstore.voucher.dto.SaveVoucherRequest;
import com.laptopstore.voucher.service.AdminVoucherService;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("dev & demo & !prod & !production")
public class DemoStoreDataService {

    public static final String INITIAL_IMPORT_REF = "DEMO-INIT-01";
    public static final String HISTORICAL_IMPORT_REF = "DEMO-HIST-01";
    public static final String DEMO_VOUCHER_CODE = "LAP300";
    public static final String DEMO_PENDING_A32_ORDER_CODE = "DH-DEMO-COD-A32";
    public static final String DEMO_EXPIRED_WARRANTY_ORDER_CODE = "DH-DEMO-EXPIRED-01";
    public static final String DEMO_RECENT_DELIVERED_ORDER_CODE = "DH-DEMO-RECENT-01";

    private static final String DEMO_SUPPLIER_CODE = "NCC-DIGI";
    private static final String DEMO_ADMIN_EMAIL = "admin@example.test";
    private static final String DEMO_CUSTOMER_A_EMAIL = "customer-a@example.test";
    private static final String DEMO_CUSTOMER_B_EMAIL = "customer-b@example.test";

    private record SeedStock(int quantity, long unitCost) {}

    private record VariantSnapshot(
        long variantId,
        String sku,
        String productName,
        String configuration,
        long unitPrice,
        int warrantyMonths
    ) {}

    // A15-8 được giữ tồn = 0 theo kịch bản minh họa hết hàng trong tài liệu định hướng.
    private static final Map<String, SeedStock> INITIAL_STOCK = buildInitialStock();

    private static Map<String, SeedStock> buildInitialStock() {
        Map<String, SeedStock> stock = new LinkedHashMap<>();
        stock.put("A15-16", new SeedStock(2, 15_800_000L));
        stock.put("A15-32", new SeedStock(1, 16_800_000L));
        stock.put("A15-16T", new SeedStock(2, 17_600_000L));
        stock.put("B14-16", new SeedStock(3, 16_200_000L));
        stock.put("B14-32", new SeedStock(3, 18_400_000L));
        stock.put("C16-16G", new SeedStock(2, 24_900_000L));
        stock.put("C16-32G", new SeedStock(2, 27_800_000L));
        stock.put("A14-8", new SeedStock(4, 11_800_000L));
        stock.put("A14-16", new SeedStock(3, 13_100_000L));
        stock.put("B15-16", new SeedStock(2, 19_200_000L));
        stock.put("B15-32", new SeedStock(2, 22_900_000L));
        stock.put("C14-16", new SeedStock(2, 21_200_000L));
        stock.put("C14-32", new SeedStock(2, 24_400_000L));
        return Map.copyOf(stock);
    }

    private final JdbcTemplate db;
    private final InventoryService inventoryService;
    private final AdminVoucherService adminVoucherService;

    public DemoStoreDataService(
        JdbcTemplate db,
        InventoryService inventoryService,
        AdminVoucherService adminVoucherService
    ) {
        this.db = db;
        this.inventoryService = inventoryService;
        this.adminVoucherService = adminVoucherService;
    }

    @Transactional
    public void seedInitialInventoryAndVoucher() {
        seedInitialInventoryIfAbsent();
        seedDemoVoucherIfAbsent();
        seedDefenseOrdersIfAbsent();
    }

    private void seedInitialInventoryIfAbsent() {
        Boolean alreadyImported = db.queryForObject(
            "SELECT EXISTS (SELECT 1 FROM stock_movements WHERE kind = 'IMPORT' AND reference_code = ?)",
            Boolean.class,
            INITIAL_IMPORT_REF
        );
        if (Boolean.TRUE.equals(alreadyImported)) {
            return;
        }

        Long adminId = findActiveUserId(DEMO_ADMIN_EMAIL, "ADMIN");
        Long supplierId = findActiveSupplierId();
        if (adminId == null || supplierId == null) {
            return;
        }

        Map<String, Long> variantIdsBySku = new LinkedHashMap<>();
        db.query(
            "SELECT sku, id FROM product_variants WHERE active = true",
            rs -> {
                variantIdsBySku.put(rs.getString("sku"), rs.getLong("id"));
            }
        );

        List<ImportBatchLineRequest> lines = new ArrayList<>();
        for (Map.Entry<String, SeedStock> entry : INITIAL_STOCK.entrySet()) {
            Long variantId = variantIdsBySku.get(entry.getKey());
            if (variantId != null) {
                lines.add(new ImportBatchLineRequest(
                    variantId,
                    entry.getValue().quantity(),
                    entry.getValue().unitCost()
                ));
            }
        }
        if (lines.isEmpty()) {
            return;
        }

        inventoryService.importStockBatch(
            adminId,
            new ImportStockBatchRequest(
                supplierId,
                INITIAL_IMPORT_REF,
                lines,
                "Lô tồn kho khởi tạo tự động cho môi trường demo"
            )
        );
    }

    private void seedDemoVoucherIfAbsent() {
        Boolean voucherExists = db.queryForObject(
            "SELECT EXISTS (SELECT 1 FROM vouchers WHERE code = ?)",
            Boolean.class,
            DEMO_VOUCHER_CODE
        );
        if (Boolean.TRUE.equals(voucherExists)) {
            return;
        }

        adminVoucherService.create(new SaveVoucherRequest(
            DEMO_VOUCHER_CODE,
            DiscountType.FIXED,
            300_000L,
            null,
            15_000_000L,
            100,
            5,
            Instant.parse("2026-01-01T00:00:00Z"),
            Instant.parse("2028-12-31T23:59:59Z"),
            true
        ));
    }

    private void seedDefenseOrdersIfAbsent() {
        Long adminId = findActiveUserId(DEMO_ADMIN_EMAIL, "ADMIN");
        Long supplierId = findActiveSupplierId();
        Long customerAId = findActiveUserId(DEMO_CUSTOMER_A_EMAIL, "CUSTOMER");
        Long customerBId = findActiveUserId(DEMO_CUSTOMER_B_EMAIL, "CUSTOMER");
        if (adminId == null || supplierId == null || customerAId == null || customerBId == null) {
            return;
        }

        VariantSnapshot a15 = findVariantSnapshot("A15-32");
        VariantSnapshot b14 = findVariantSnapshot("B14-32");
        if (a15 == null || b14 == null) {
            return;
        }

        Long lap300Id = findVoucherId(DEMO_VOUCHER_CODE);
        Instant now = Instant.now();

        // 1. Đơn COD chờ xác nhận mua A15-32 của Khách B (COD PENDING không giữ kho -> tồn A15-32 vẫn = 1).
        if (!orderExists(DEMO_PENDING_A32_ORDER_CODE)) {
            Instant createdAt = now.minus(Duration.ofHours(2));
            long orderId = insertCodOrder(
                DEMO_PENDING_A32_ORDER_CODE,
                customerBId,
                UUID.nameUUIDFromBytes(DEMO_PENDING_A32_ORDER_CODE.getBytes()),
                createdAt,
                "Trần Minh Bình (Demo)",
                "0902000222",
                "1 Võ Văn Ngân, Thủ Đức, TP.HCM",
                "PENDING",
                "UNPAID",
                null,
                null,
                a15.unitPrice(),
                0L,
                0L,
                null,
                null,
                null
            );
            insertOrderItem(orderId, a15, 1);
            insertOrderHistory(orderId, "PENDING", customerBId, "Đơn mẫu chờ xác nhận phục vụ kịch bản tranh chiếc A15-32 cuối cùng", createdAt);
        }

        // Nhập bù lô lịch sử cho 2 đơn đã giao để tồn khả dụng các SKU giữ nguyên đúng kịch bản demo.
        seedHistoricalImportIfAbsent(adminId, supplierId, a15, b14);

        // 2. Đơn cũ đã giao > 14 tháng trước của Khách A (bảo hành 12 tháng đã hết hạn, có dùng LAP300).
        if (!orderExists(DEMO_EXPIRED_WARRANTY_ORDER_CODE) && lap300Id != null) {
            Instant createdAt = now.minus(Duration.ofDays(430));
            Instant confirmedAt = createdAt.plus(Duration.ofHours(1));
            Instant shippedAt = createdAt.plus(Duration.ofDays(1));
            Instant deliveredAt = createdAt.plus(Duration.ofDays(3));
            long discount = 300_000L;
            long orderId = insertCodOrder(
                DEMO_EXPIRED_WARRANTY_ORDER_CODE,
                customerAId,
                UUID.nameUUIDFromBytes(DEMO_EXPIRED_WARRANTY_ORDER_CODE.getBytes()),
                createdAt,
                "Nguyễn Văn An (Demo)",
                "0901000111",
                "227 Nguyễn Văn Cừ, Quận 5, TP.HCM",
                "DELIVERED",
                "PAID",
                lap300Id,
                DEMO_VOUCHER_CODE,
                a15.unitPrice(),
                discount,
                0L,
                "GHN-DEMO-2025-01",
                deliveredAt,
                deliveredAt
            );
            insertOrderItem(orderId, a15, 1);
            insertOrderHistory(orderId, "PENDING", customerAId, "Đặt đơn mẫu áp mã LAP300", createdAt);
            insertOrderHistory(orderId, "CONFIRMED", adminId, "Xác nhận giữ hàng A15-32", confirmedAt);
            insertOrderHistory(orderId, "SHIPPING", adminId, "Bàn giao vận chuyển", shippedAt);
            insertOrderHistory(orderId, "DELIVERED", adminId, "Giao thành công và thu COD (đơn cũ hết hạn bảo hành)", deliveredAt);
            insertExportMovement(orderId, a15.variantId(), adminId, shippedAt, "Xuất kho cho đơn lịch sử mẫu " + DEMO_EXPIRED_WARRANTY_ORDER_CODE);
        }

        // 3. Đơn giao thành công gần đây (không dùng voucher) để Dashboard có sẵn biểu đồ 7 ngày và đối chiếu LAP300.
        if (!orderExists(DEMO_RECENT_DELIVERED_ORDER_CODE)) {
            Instant createdAt = now.minus(Duration.ofDays(3));
            Instant confirmedAt = createdAt.plus(Duration.ofHours(2));
            Instant shippedAt = createdAt.plus(Duration.ofHours(10));
            Instant deliveredAt = now.minus(Duration.ofDays(2));
            long orderId = insertCodOrder(
                DEMO_RECENT_DELIVERED_ORDER_CODE,
                customerBId,
                UUID.nameUUIDFromBytes(DEMO_RECENT_DELIVERED_ORDER_CODE.getBytes()),
                createdAt,
                "Trần Minh Bình (Demo)",
                "0902000222",
                "1 Võ Văn Ngân, Thủ Đức, TP.HCM",
                "DELIVERED",
                "PAID",
                null,
                null,
                b14.unitPrice(),
                0L,
                0L,
                "GHN-DEMO-RECENT-01",
                deliveredAt,
                deliveredAt
            );
            insertOrderItem(orderId, b14, 1);
            insertOrderHistory(orderId, "PENDING", customerBId, "Đặt đơn mẫu không dùng voucher", createdAt);
            insertOrderHistory(orderId, "CONFIRMED", adminId, "Xác nhận giữ hàng B14-32", confirmedAt);
            insertOrderHistory(orderId, "SHIPPING", adminId, "Bàn giao vận chuyển", shippedAt);
            insertOrderHistory(orderId, "DELIVERED", adminId, "Giao thành công và thu COD", deliveredAt);
            insertExportMovement(orderId, b14.variantId(), adminId, shippedAt, "Xuất kho cho đơn mẫu gần đây " + DEMO_RECENT_DELIVERED_ORDER_CODE);
        }
    }

    private void seedHistoricalImportIfAbsent(
        long adminId,
        long supplierId,
        VariantSnapshot a15,
        VariantSnapshot b14
    ) {
        Boolean exists = db.queryForObject(
            "SELECT EXISTS (SELECT 1 FROM stock_movements WHERE kind = 'IMPORT' AND reference_code = ?)",
            Boolean.class,
            HISTORICAL_IMPORT_REF
        );
        if (Boolean.TRUE.equals(exists)) {
            return;
        }
        inventoryService.importStockBatch(
            adminId,
            new ImportStockBatchRequest(
                supplierId,
                HISTORICAL_IMPORT_REF,
                List.of(
                    new ImportBatchLineRequest(a15.variantId(), 1, 16_800_000L),
                    new ImportBatchLineRequest(b14.variantId(), 1, 18_400_000L)
                ),
                "Lô nhập bù cho 2 đơn lịch sử mẫu của kịch bản bảo vệ"
            )
        );
    }

    private Long findActiveUserId(String email, String role) {
        List<Long> ids = db.queryForList(
            "SELECT id FROM users WHERE lower(btrim(email)) = ? AND role = ? AND deleted_at IS NULL",
            Long.class,
            email,
            role
        );
        return ids.isEmpty() ? null : ids.getFirst();
    }

    private Long findActiveSupplierId() {
        List<Long> ids = db.queryForList(
            "SELECT id FROM suppliers WHERE code = ? AND active = true",
            Long.class,
            DEMO_SUPPLIER_CODE
        );
        return ids.isEmpty() ? null : ids.getFirst();
    }

    private Long findVoucherId(String code) {
        List<Long> ids = db.queryForList(
            "SELECT id FROM vouchers WHERE code = ?",
            Long.class,
            code
        );
        return ids.isEmpty() ? null : ids.getFirst();
    }

    private VariantSnapshot findVariantSnapshot(String sku) {
        List<VariantSnapshot> rows = db.query(
            """
            SELECT v.id,
                   v.sku,
                   p.name AS product_name,
                   c.series || ' ' || c.model || ' / ' || v.ram_gb || 'GB / ' || v.ssd_gb || 'GB / ' || g.model || ' / ' || v.color AS config,
                   coalesce(v.sale_price, v.list_price) AS unit_price,
                   v.warranty_months
            FROM product_variants v
            JOIN products p ON p.id = v.product_id
            JOIN cpus c ON c.id = v.cpu_id
            JOIN gpus g ON g.id = v.gpu_id
            WHERE v.sku = ? AND v.active = true
            """,
            (rs, rowNum) -> new VariantSnapshot(
                rs.getLong("id"),
                rs.getString("sku"),
                rs.getString("product_name"),
                rs.getString("config"),
                rs.getLong("unit_price"),
                rs.getInt("warranty_months")
            ),
            sku
        );
        return rows.isEmpty() ? null : rows.getFirst();
    }

    private boolean orderExists(String orderCode) {
        Boolean exists = db.queryForObject(
            "SELECT EXISTS (SELECT 1 FROM orders WHERE order_code = ?)",
            Boolean.class,
            orderCode
        );
        return Boolean.TRUE.equals(exists);
    }

    private long insertCodOrder(
        String orderCode,
        long userId,
        UUID requestKey,
        Instant createdAt,
        String recipient,
        String phone,
        String shippingAddress,
        String status,
        String paymentStatus,
        Long voucherId,
        String voucherCode,
        long subtotal,
        long discount,
        long shippingFee,
        String trackingCode,
        Instant deliveredAt,
        Instant paidAt
    ) {
        Long id = db.queryForObject(
            """
            INSERT INTO orders (
                order_code, user_id, request_key, created_at, recipient, phone, shipping_address,
                status, payment_method, payment_status, voucher_id, voucher_code,
                subtotal, discount, shipping_fee, tracking_code, delivered_at, paid_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'COD', ?, ?, ?, ?, ?, ?, ?, ?, ?)
            RETURNING id
            """,
            Long.class,
            orderCode,
            userId,
            requestKey,
            Timestamp.from(createdAt),
            recipient,
            phone,
            shippingAddress,
            status,
            paymentStatus,
            voucherId,
            voucherCode,
            subtotal,
            discount,
            shippingFee,
            trackingCode,
            deliveredAt == null ? null : Timestamp.from(deliveredAt),
            paidAt == null ? null : Timestamp.from(paidAt)
        );
        if (id == null) {
            throw new IllegalStateException("Không thể tạo đơn demo " + orderCode);
        }
        return id;
    }

    private void insertOrderItem(long orderId, VariantSnapshot v, int quantity) {
        db.update(
            """
            INSERT INTO order_items (
                order_id, variant_id, product_name, sku, configuration, warranty_months, unit_price, quantity
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
            """,
            orderId,
            v.variantId(),
            v.productName(),
            v.sku(),
            v.configuration(),
            v.warrantyMonths(),
            v.unitPrice(),
            quantity
        );
    }

    private void insertOrderHistory(long orderId, String status, long actorId, String reason, Instant changedAt) {
        db.update(
            """
            INSERT INTO order_status_history (order_id, status, actor_id, reason, changed_at)
            VALUES (?, ?, ?, ?, ?)
            """,
            orderId,
            status,
            actorId,
            reason,
            Timestamp.from(changedAt)
        );
    }

    private void insertExportMovement(long orderId, long variantId, long actorId, Instant createdAt, String reason) {
        db.update(
            """
            INSERT INTO stock_movements (
                variant_id, kind, delta, damaged_qty, order_id, reason, actor_id, created_at
            ) VALUES (?, 'EXPORT', -1, 0, ?, ?, ?, ?)
            """,
            variantId,
            orderId,
            reason,
            actorId,
            Timestamp.from(createdAt)
        );
    }
}
