package com.laptopstore;

import java.util.UUID;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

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
        String schema = schema("repository");
        registry.add("spring.datasource.url", () -> URL + "?currentSchema=" + schema);
        registry.add("spring.datasource.username", () -> USER);
        registry.add("spring.datasource.password", () -> PASSWORD);
        registry.add("spring.flyway.schemas", () -> schema);
    }
}
