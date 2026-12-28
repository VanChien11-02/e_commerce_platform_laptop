package com.laptopstore.user;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

// Both production closure readers are now wired:
// TV3 provides OrderAccountClosureQuery (OrderReader) and TV4 provides PaymentRefundReader (RefundReader).
final class ClosureFixtures {
    private ClosureFixtures() {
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
