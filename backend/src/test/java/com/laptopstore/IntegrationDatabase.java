package com.laptopstore;

import java.util.UUID;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;

// Fail repository tests if external connection settings bypass the guarded test database.
@TestPropertySource(properties = {
        "app.mail.enabled=false",
        "spring.flyway.url=jdbc:postgresql://127.0.0.1:1/unreachable",
        "spring.datasource.hikari.jdbc-url=jdbc:postgresql://127.0.0.1:1/unreachable"
})
public abstract class IntegrationDatabase {
    private static final String URL = required("TEST_DB_URL");
    private static final String USER = required("TEST_DB_USERNAME");
    private static final String PASSWORD = required("TEST_DB_PASSWORD");

    static {
        if (!URL.matches("jdbc:postgresql://[a-zA-Z0-9._-]+(:[0-9]{1,5})?/laptop_store_test")) {
            throw new IllegalStateException("TEST_DB_URL must point to laptop_store_test without options");
        }
    }

    private static String required(String key) {
        String value = System.getenv(key);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(key + " is required");
        }
        return value;
    }

    protected static String schema(String prefix) {
        return prefix + "_" + UUID.randomUUID().toString().replace("-", "");
    }

    protected static DriverManagerDataSource dataSource(String schema) {
        return new DriverManagerDataSource(URL + "?currentSchema=" + schema, USER, PASSWORD);
    }

    @DynamicPropertySource
    static void repositoryDatabase(DynamicPropertyRegistry registry) {
        // Keep every integration profile on an ephemeral test key, including dev,demo.
        registry.add("app.jwt.private-key-path", () -> "");
        registry.add("app.jwt.public-key-path", () -> "");
        registry.add("app.jwt.issuer", () -> "laptop-store");
        registry.add("app.jwt.audience", () -> "laptop-store-api");

        String schema = schema("repository");
        String url = URL + "?currentSchema=" + schema;
        registry.add("spring.datasource.url", () -> url);
        registry.add("spring.datasource.username", () -> USER);
        registry.add("spring.datasource.password", () -> PASSWORD);
        registry.add("spring.datasource.hikari.jdbc-url", () -> url);
        registry.add("spring.datasource.hikari.username", () -> USER);
        registry.add("spring.datasource.hikari.password", () -> PASSWORD);
        registry.add("spring.datasource.hikari.schema", () -> schema);
        // Mỗi ngữ cảnh Spring có một pool riêng. Ca tranh chấp dùng một khóa và ba luồng chờ.
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> 5);
        registry.add("spring.datasource.hikari.minimum-idle", () -> 0);
        registry.add("spring.flyway.url", () -> url);
        registry.add("spring.flyway.user", () -> USER);
        registry.add("spring.flyway.password", () -> PASSWORD);
        registry.add("spring.flyway.default-schema", () -> schema);
        registry.add("spring.flyway.schemas", () -> schema);
    }
}
