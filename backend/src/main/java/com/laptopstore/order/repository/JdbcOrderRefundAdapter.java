package com.laptopstore.order.repository;

import com.laptopstore.order.port.OrderRefundPort;
import java.util.List;
import org.springframework.context.annotation.Fallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Adapter JDBC mặc định cho {@link OrderRefundPort} khi TV3 chạy độc lập trên main.
 * Khớp chính xác hành vi {@code OrderRefundService} của TV4: khóa {@code bank_transactions}
 * theo {@code id ASC FOR UPDATE}, nâng các khoản đã {@code VERIFIED} chưa {@code REFUNDED}
 * sang {@code refund_status = 'PENDING', refund_amount = amount}, tuyệt đối không sửa dòng đã {@code REFUNDED}.
 */
@Repository
@Fallback
public class JdbcOrderRefundAdapter implements OrderRefundPort {

    private final JdbcTemplate jdbcTemplate;

    public JdbcOrderRefundAdapter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public int markOrderTransactionsPendingRefund(Long orderId, String reason) {
        if (orderId == null) {
            return 0;
        }
        List<BankTxRow> locked = jdbcTemplate.query(
            """
            SELECT id, amount, status, refund_status, note
            FROM bank_transactions
            WHERE order_id = ?
            ORDER BY id ASC
            FOR UPDATE
            """,
            (rs, rowNum) -> new BankTxRow(
                rs.getLong("id"),
                rs.getLong("amount"),
                rs.getString("status"),
                rs.getString("refund_status"),
                rs.getString("note")
            ),
            orderId
        );

        String suffix = (reason == null || reason.isBlank())
            ? "Chờ hoàn tiền do hủy/hoàn đơn hàng"
            : reason.trim();

        int updatedCount = 0;
        for (BankTxRow tx : locked) {
            if (!"VERIFIED".equals(tx.status()) || "REFUNDED".equals(tx.refundStatus())) {
                continue;
            }
            String nextNote = (tx.note() == null || tx.note().isBlank())
                ? suffix
                : tx.note().trim() + " · " + suffix;
            jdbcTemplate.update(
                """
                UPDATE bank_transactions
                SET refund_status = 'PENDING',
                    refund_amount = ?,
                    note = ?
                WHERE id = ?
                """,
                tx.amount(),
                nextNote,
                tx.id()
            );
            updatedCount++;
        }
        return updatedCount;
    }

    private record BankTxRow(long id, long amount, String status, String refundStatus, String note) {
    }
}
