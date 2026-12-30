package com.laptopstore.order.repository;

import com.laptopstore.order.port.OrderClock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class PostgresOrderClock implements OrderClock {

    private final JdbcTemplate jdbcTemplate;

    public PostgresOrderClock(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public Instant now() {
        OffsetDateTime current = jdbcTemplate.queryForObject("SELECT clock_timestamp()", OffsetDateTime.class);
        if (current == null) {
            throw new IllegalStateException("Không thể đọc thời điểm hiện tại từ PostgreSQL.");
        }
        return current.toInstant().truncatedTo(ChronoUnit.MICROS);
    }
}
