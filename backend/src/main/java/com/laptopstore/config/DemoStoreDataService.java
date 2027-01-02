package com.laptopstore.config;

import com.laptopstore.inventory.dto.ImportBatchLineRequest;
import com.laptopstore.inventory.dto.ImportStockBatchRequest;
import com.laptopstore.inventory.service.InventoryService;
import com.laptopstore.voucher.dto.DiscountType;
import com.laptopstore.voucher.dto.SaveVoucherRequest;
import com.laptopstore.voucher.service.AdminVoucherService;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
@Profile("dev & demo & !prod & !production")
public class DemoStoreDataService {

    public static final String INITIAL_IMPORT_REF = "DEMO-INIT-01";
    public static final String DEMO_VOUCHER_CODE = "LAP300";
    private static final String DEMO_SUPPLIER_CODE = "NCC-DIGI";
    private static final String DEMO_ADMIN_EMAIL = "admin@example.test";

    private record SeedStock(int quantity, long unitCost) {}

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

    public void seedInitialInventoryAndVoucher() {
        seedInitialInventoryIfAbsent();
        seedDemoVoucherIfAbsent();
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

        List<Long> adminIds = db.queryForList(
            "SELECT id FROM users WHERE lower(btrim(email)) = ? AND role = 'ADMIN' AND deleted_at IS NULL",
            Long.class,
            DEMO_ADMIN_EMAIL
        );
        List<Long> supplierIds = db.queryForList(
            "SELECT id FROM suppliers WHERE code = ? AND active = true",
            Long.class,
            DEMO_SUPPLIER_CODE
        );
        if (adminIds.isEmpty() || supplierIds.isEmpty()) {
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
            adminIds.getFirst(),
            new ImportStockBatchRequest(
                supplierIds.getFirst(),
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
}
