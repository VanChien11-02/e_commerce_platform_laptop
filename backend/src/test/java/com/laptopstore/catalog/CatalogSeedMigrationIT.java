package com.laptopstore.catalog;

import com.laptopstore.IntegrationDatabase;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.assertj.core.api.Assertions.assertThat;

class CatalogSeedMigrationIT extends IntegrationDatabase {
    private final String schema = schema("catalog_seed");
    private final DriverManagerDataSource source = dataSource(schema);
    private final JdbcTemplate db = new JdbcTemplate(source);

    private void migrate(String target) {
        Flyway.configure().dataSource(source).schemas(schema).target(target).load().migrate();
    }

    @Test
    void installsV6OnEmptySchema() {
        migrate("latest");

        assertThat(db.queryForObject(
            "SELECT count(*) FROM brands WHERE name IN ('Dell', 'Lenovo', 'ASUS')", Integer.class)).isEqualTo(3);
        assertThat(db.queryForObject(
            "SELECT count(*) FROM categories WHERE name IN ('Học tập & Sinh viên', 'Doanh nhân & Văn phòng', 'Lập trình', 'Đồ họa & Gaming')",
            Integer.class)).isEqualTo(4);
        assertThat(db.queryForObject(
            "SELECT count(*) FROM products WHERE slug IN ('dell-a15-gen13', 'lenovo-b14-pro', 'asus-studio-c16', 'dell-a14-lite', 'lenovo-b15-ultra', 'asus-creator-c14')",
            Integer.class)).isEqualTo(6);
        assertThat(db.queryForObject(
            "SELECT count(*) FROM product_variants WHERE sku IN ('A15-8', 'A15-16', 'A15-32', 'A15-16T', 'B14-16', 'B14-32', 'C16-16G', 'C16-32G', 'A14-8', 'A14-16', 'B15-16', 'B15-32', 'C14-16', 'C14-32')",
            Integer.class)).isEqualTo(14);
        assertThat(db.queryForObject(
            "SELECT count(*) FROM suppliers WHERE code IN ('NCC-DIGI', 'NCC-TECH')", Integer.class)).isEqualTo(2);
    }

    @Test
    void upgradesFromV5PreservingExistingNonCollidingData() {
        migrate("5");
        db.update("INSERT INTO brands (name) VALUES ('Hãng Có Sẵn')");
        db.update("INSERT INTO categories (name) VALUES ('Danh Mục Cũ')");
        db.update("INSERT INTO suppliers (code, name, active) VALUES ('SUP-OLD', 'NCC Cũ', true)");

        migrate("latest");

        assertThat(db.queryForObject(
            "SELECT count(*) FROM brands WHERE name = 'Hãng Có Sẵn'", Integer.class)).isEqualTo(1);
        assertThat(db.queryForObject(
            "SELECT count(*) FROM categories WHERE name = 'Danh Mục Cũ'", Integer.class)).isEqualTo(1);
        assertThat(db.queryForObject(
            "SELECT count(*) FROM suppliers WHERE code = 'SUP-OLD'", Integer.class)).isEqualTo(1);
        assertThat(db.queryForObject("SELECT count(*) FROM brands", Integer.class)).isEqualTo(4);
        assertThat(db.queryForObject("SELECT count(*) FROM suppliers", Integer.class)).isEqualTo(3);
    }
}
