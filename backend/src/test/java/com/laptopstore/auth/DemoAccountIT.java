package com.laptopstore.auth;

import com.laptopstore.IntegrationDatabase;
import com.laptopstore.config.DemoAccountInitializer;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

// Neither the demo profile nor exported JWT settings may select a deployment key during tests.
@SpringBootTest(properties = {
        "JWT_PRIVATE_KEY_PATH=missing-deployment-private.pem",
        "JWT_PUBLIC_KEY_PATH=missing-deployment-public.pem"
})
@ActiveProfiles({"dev", "demo"})
class DemoAccountIT extends IntegrationDatabase {
    private static final String ADMIN_PASSWORD = UUID.randomUUID().toString().substring(0, 8);
    @Autowired DemoAccountInitializer initializer;
    @Autowired JdbcTemplate db;
    @Autowired PasswordEncoder passwords;

    @DynamicPropertySource
    static void passwords(DynamicPropertyRegistry registry) {
        registry.add("DEMO_ADMIN_PASSWORD", () -> "\uFEFF " + ADMIN_PASSWORD + "\u00a0");
        registry.add("DEMO_CUSTOMER_A_PASSWORD", () -> UUID.randomUUID().toString());
        registry.add("DEMO_CUSTOMER_B_PASSWORD", () -> UUID.randomUUID().toString());
    }

    @Test
    void rerunDoesNotElevateOrResetAnExistingAccount() throws Exception {
        assertThat(db.queryForObject("select count(*) from users where role = 'CUSTOMER'", Integer.class)).isEqualTo(2);
        var hash = db.queryForObject("select password_hash from users where role = 'ADMIN'", String.class);
        assertThat(passwords.matches(ADMIN_PASSWORD, hash)).isTrue();
        db.update("update users set role = 'CUSTOMER', password_hash = 'fixture' where role = 'ADMIN'");
        initializer.run();
        assertThat(db.queryForObject("select count(*) from users", Integer.class)).isEqualTo(3);
        assertThat(db.queryForObject("select count(*) from users where role = 'CUSTOMER' and password_hash = 'fixture'",
                Integer.class)).isOne();
    }
}
