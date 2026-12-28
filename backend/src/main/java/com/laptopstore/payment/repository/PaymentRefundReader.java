package com.laptopstore.payment.repository;

import com.laptopstore.config.AccountClosureChecksAdapter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
public class PaymentRefundReader implements AccountClosureChecksAdapter.RefundReader {

    private static final String HAS_PENDING_REFUND_SQL = """
        SELECT EXISTS (
            SELECT 1
            FROM bank_transactions b
            JOIN orders o ON o.id = b.order_id
            WHERE o.user_id = ?
              AND b.refund_status = 'PENDING'
        )
        """;

    private final JdbcTemplate jdbcTemplate;

    public PaymentRefundReader(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean hasPendingRefund(Long userId) {
        Boolean exists = jdbcTemplate.queryForObject(HAS_PENDING_REFUND_SQL, Boolean.class, userId);
        if (exists == null) {
            throw new IllegalStateException("Pending refund check returned null");
        }
        return exists;
    }
}
