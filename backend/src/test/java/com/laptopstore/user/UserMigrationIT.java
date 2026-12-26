package com.laptopstore.user;

import com.laptopstore.IntegrationDatabase;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.assertj.core.api.Assertions.assertThat;

class UserMigrationIT extends IntegrationDatabase {
    private final String schema = schema("migration");
    private final DriverManagerDataSource source = dataSource(schema);
    private final JdbcTemplate db = new JdbcTemplate(source);

    private void migrate(String target) {
        Flyway.configure().dataSource(source).schemas(schema).target(target).load().migrate();
    }

    @Test
    void installsOnEmptyDatabase() {
        migrate("latest");
        verifySchema();
    }

    @Test
    void upgradesV1WithoutLosingUsersOrTheirOrders() {
        migrate("1");
        db.update("""
            insert into users (email, password_hash, full_name, role, active) values
              ('active@example.org', 'fixture', 'Active', 'CUSTOMER', true),
              ('locked@example.org', 'fixture', 'Locked', 'CUSTOMER', false),
              ('admin@example.org', 'fixture', 'Admin', 'ADMIN', true)
            """);
        db.update("""
            insert into orders (order_code, user_id, request_key, recipient, phone, shipping_address,
                                payment_method, subtotal)
            select 'ORD-1', id, gen_random_uuid(), 'Locked', '0900000000', 'Ha Noi', 'COD', 100
            from users where not active
            """);
        String users = "select id, email, role, created_at from users order by id";
        String orders = "select id, user_id, order_code from orders order by id";
        var beforeUsers = db.queryForList(users);
        var beforeOrders = db.queryForList(orders);
        assertThat(beforeUsers).hasSize(3);
        assertThat(beforeOrders).hasSize(1);

        migrate("latest");

        assertThat(db.queryForList(users)).isEqualTo(beforeUsers);
        assertThat(db.queryForList(orders)).isEqualTo(beforeOrders);
        assertThat(db.queryForList("select email from users where deleted_at is not null", String.class))
                .containsExactly("locked@example.org");
        verifySchema();
    }

    private List<String> columns(String table) {
        return db.queryForList("""
            select column_name from information_schema.columns
            where table_schema = current_schema() and table_name = ?
            """, String.class, table);
    }

    private void verifySchema() {
        assertThat(columns("users")).containsExactlyInAnyOrder("id", "email", "password_hash",
                "full_name", "phone", "address", "role", "created_at", "deleted_at");
        assertThat(columns("auth_sessions")).containsExactlyInAnyOrder("id", "user_id",
                "refresh_token_hash", "created_at", "expires_at", "revoked_at");
        assertThat(columns("auth_refresh_history")).containsExactlyInAnyOrder("token_hash", "session_id");
        assertThat(db.queryForList("""
            select table_name from information_schema.columns
            where table_schema = current_schema() and column_name = 'active'
            """, String.class)).contains("products", "product_variants", "vouchers", "suppliers");
        assertThat(db.queryForList("select indexname from pg_indexes where schemaname = current_schema()",
                String.class)).contains("users_email_ci", "auth_sessions_by_user", "auth_refresh_history_by_session");
    }
}
