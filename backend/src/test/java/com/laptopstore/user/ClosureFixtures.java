package com.laptopstore.user;

import com.laptopstore.config.AccountClosureChecksAdapter.OrderReader;
import com.laptopstore.config.AccountClosureChecksAdapter.RefundReader;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;

// Exercise the proposed cross-module contract against V1 without shipping SQL owned by TV3/TV4.
@TestConfiguration(proxyBeanMethods = false)
class ClosureFixtures {
    @Bean
    OrderReader orders(JdbcTemplate db) {
        return id -> db.queryForObject("""
                select exists(select 1 from orders where user_id = ?
                        and status in ('PENDING', 'CONFIRMED', 'SHIPPING', 'RETURNING'))
                """, Boolean.class, id);
    }

    @Bean
    @ConditionalOnMissingBean(RefundReader.class)
    RefundReader refunds(JdbcTemplate db) {
        return id -> db.queryForObject("""
                select exists(select 1 from bank_transactions b join orders o on b.order_id = o.id
                        where o.user_id = ? and b.refund_status = 'PENDING')
                """, Boolean.class, id);
    }

    static long order(JdbcTemplate db, long userId, String status) {
        boolean delivered = status.equals("DELIVERED");
        var key = UUID.randomUUID();
        return db.queryForObject("""
                insert into orders(order_code, user_id, request_key, recipient, phone, shipping_address,
                                   status, payment_method, subtotal, cancel_reason, delivered_at, payment_status, paid_at)
                values (?, ?, ?, 'An', '012345678', 'Hà Nội', ?, 'COD', 100, ?,
                        case when ? then now() end, ?, case when ? then now() end) returning id
                """, Long.class, key.toString(), userId, key, status, status.equals("CANCELLED") ? "Hủy" : null,
                delivered, delivered ? "PAID" : "UNPAID", delivered);
    }

    static void pendingRefund(JdbcTemplate db, long orderId, long adminId) {
        db.update("""
                insert into bank_transactions(receiving_account, bank_reference, amount, transfer_note, credited_at,
                        recorded_by, order_id, status, verified_by, verified_at, refund_status, refund_amount)
                values ('test', ?, 100, 'test', now(), ?, ?, 'VERIFIED', ?, now(), 'PENDING', 100)
                """, UUID.randomUUID().toString(), adminId, orderId, adminId);
    }
}
