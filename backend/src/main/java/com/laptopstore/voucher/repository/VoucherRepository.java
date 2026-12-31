package com.laptopstore.voucher.repository;

import com.laptopstore.voucher.dto.DiscountType;
import com.laptopstore.voucher.dto.SaveVoucherRequest;
import com.laptopstore.voucher.dto.VoucherResponse;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class VoucherRepository {
    private final JdbcTemplate jdbc;
    private static final String READ = """
        SELECT v.*, coalesce(u.usage_count, 0) AS usage_count
        FROM vouchers v
        LEFT JOIN (
            SELECT voucher_id, count(*) AS usage_count FROM orders
            WHERE voucher_id IS NOT NULL AND status NOT IN ('CANCELLED', 'RETURNED')
              AND NOT (payment_method = 'QR' AND status = 'PENDING' AND hold_until <= clock_timestamp())
            GROUP BY voucher_id
        ) u ON u.voucher_id = v.id
        """;
    private static final RowMapper<VoucherResponse> ROW = (rs, row) -> new VoucherResponse(
        rs.getLong("id"), rs.getString("code"), DiscountType.valueOf(rs.getString("discount_type")),
        rs.getLong("discount_value"), rs.getObject("max_discount", Long.class), rs.getLong("min_subtotal"),
        rs.getObject("usage_limit", Integer.class), rs.getObject("usage_limit_per_user", Integer.class),
        rs.getTimestamp("starts_at").toInstant(), rs.getTimestamp("ends_at").toInstant(),
        rs.getBoolean("active"), rs.getLong("usage_count")
    );

    public VoucherRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    public List<VoucherResponse> list() { return jdbc.query(READ + " ORDER BY v.id DESC", ROW); }
    public Optional<VoucherResponse> find(Long id) {
        return jdbc.query(READ + " WHERE v.id = ?", ROW, id).stream().findFirst();
    }
    public Long create(SaveVoucherRequest value) {
        return jdbc.queryForObject("""
            INSERT INTO vouchers (code, discount_type, discount_value, max_discount, min_subtotal,
                usage_limit, usage_limit_per_user, starts_at, ends_at, active)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id
            """, Long.class, values(value));
    }
    public boolean update(Long id, SaveVoucherRequest value) {
        Object[] fields = values(value);
        Object[] args = java.util.Arrays.copyOf(fields, fields.length + 1);
        args[fields.length] = id;
        return jdbc.update("""
            UPDATE vouchers SET code = ?, discount_type = ?, discount_value = ?, max_discount = ?,
                min_subtotal = ?, usage_limit = ?, usage_limit_per_user = ?, starts_at = ?, ends_at = ?, active = ?
            WHERE id = ?
            """, args) == 1;
    }
    public boolean setActive(Long id, boolean active) {
        return jdbc.update("UPDATE vouchers SET active = ? WHERE id = ?", active, id) == 1;
    }
    private Object[] values(SaveVoucherRequest value) {
        return new Object[]{ value.code(), value.discountType().name(), value.discountValue(), value.maxDiscount(),
            value.minOrderSubtotal(), value.usageLimit(), value.usageLimitPerUser(),
            Timestamp.from(value.startsAt()), Timestamp.from(value.endsAt()), value.active() };
    }
}
