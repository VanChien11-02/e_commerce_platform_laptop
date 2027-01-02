package com.laptopstore.config;

import com.laptopstore.IntegrationDatabase;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
    "JWT_PRIVATE_KEY_PATH=missing-deployment-private.pem",
    "JWT_PUBLIC_KEY_PATH=missing-deployment-public.pem"
})
@ActiveProfiles({"dev", "demo"})
class DemoStoreDataPostgresIT extends IntegrationDatabase {

    @Autowired
    DemoStoreDataInitializer initializer;

    @Autowired
    JdbcTemplate db;

    @DynamicPropertySource
    static void passwords(DynamicPropertyRegistry registry) {
        registry.add("DEMO_ADMIN_PASSWORD", () -> "Admin-" + UUID.randomUUID().toString().substring(0, 8));
        registry.add("DEMO_CUSTOMER_A_PASSWORD", () -> "CustA-" + UUID.randomUUID().toString().substring(0, 8));
        registry.add("DEMO_CUSTOMER_B_PASSWORD", () -> "CustB-" + UUID.randomUUID().toString().substring(0, 8));
    }

    @Test
    void seedsInitialStockAndLap300VoucherIdempotently() {
        assertThat(availableQty("A15-8")).isZero();
        assertThat(availableQty("A15-16")).isEqualTo(2);
        assertThat(availableQty("A15-32")).isEqualTo(1);
        assertThat(availableQty("A15-16T")).isEqualTo(2);
        assertThat(availableQty("B14-32")).isEqualTo(3);
        assertThat(availableQty("C16-16G")).isEqualTo(2);

        assertThat(db.queryForObject(
            "SELECT count(*) FROM vouchers WHERE code = 'LAP300' AND discount_type = 'FIXED' AND discount_value = 300000 AND min_subtotal = 15000000 AND active = true",
            Integer.class
        )).isOne();

        // Kịch bản bảo vệ 5 phút: đơn COD A15-32 chờ xác nhận + đơn cũ hết hạn bảo hành (có LAP300) + đơn giao gần đây.
        assertThat(db.queryForObject(
            "SELECT status FROM orders WHERE order_code = 'DH-DEMO-COD-A32'",
            String.class
        )).isEqualTo("PENDING");
        assertThat(db.queryForObject(
            "SELECT count(*) FROM order_warranties WHERE order_code = 'DH-DEMO-EXPIRED-01' AND expires_on < (now() AT TIME ZONE 'Asia/Ho_Chi_Minh')::date",
            Integer.class
        )).isOne();
        assertThat(db.queryForObject(
            "SELECT voucher_code FROM orders WHERE order_code = 'DH-DEMO-EXPIRED-01'",
            String.class
        )).isEqualTo("LAP300");
        assertThat(db.queryForObject(
            "SELECT status FROM orders WHERE order_code = 'DH-DEMO-RECENT-01'",
            String.class
        )).isEqualTo("DELIVERED");

        // Chạy lại nhiều lần không nhân đôi tồn kho và không ném lỗi trùng mã.
        initializer.run();
        initializer.run();

        assertThat(availableQty("A15-32")).isEqualTo(1);
        assertThat(availableQty("A15-16")).isEqualTo(2);
        assertThat(availableQty("B14-32")).isEqualTo(3);
        assertThat(db.queryForObject(
            "SELECT count(*) FROM stock_movements WHERE reference_code = 'DEMO-INIT-01'",
            Integer.class
        )).isEqualTo(13);
        assertThat(db.queryForObject(
            "SELECT count(*) FROM vouchers WHERE code = 'LAP300'",
            Integer.class
        )).isOne();
        assertThat(db.queryForObject(
            "SELECT count(*) FROM orders WHERE order_code IN ('DH-DEMO-COD-A32', 'DH-DEMO-EXPIRED-01', 'DH-DEMO-RECENT-01')",
            Integer.class
        )).isEqualTo(3);
    }

    private Integer availableQty(String sku) {
        return db.queryForObject(
            "SELECT s.available_qty FROM sku_inventory s JOIN product_variants v ON v.id = s.variant_id WHERE v.sku = ?",
            Integer.class,
            sku
        );
    }
}
