package com.laptopstore.payment.repository;

import com.laptopstore.payment.port.PaymentClock;
import java.time.Instant;
import java.time.OffsetDateTime;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class PostgresPaymentClock implements PaymentClock {
    private final JdbcTemplate jdbcTemplate;

    public PostgresPaymentClock(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public Instant now() {
        OffsetDateTime current = jdbcTemplate.queryForObject(
            "SELECT clock_timestamp()",
            OffsetDateTime.class
        );
        if (current == null) {
            throw new IllegalStateException("Không thể đọc thời gian từ PostgreSQL clock_timestamp().");
        }
        return current.toInstant();
    }
}
