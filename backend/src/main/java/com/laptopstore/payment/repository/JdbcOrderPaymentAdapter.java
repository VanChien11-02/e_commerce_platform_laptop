package com.laptopstore.payment.repository;

import com.laptopstore.common.AppException;
import com.laptopstore.payment.port.LockedQrOrder;
import com.laptopstore.payment.port.OrderPaymentDetailView;
import com.laptopstore.payment.port.OrderPaymentPort;
import com.laptopstore.payment.port.QrOrderQueueItem;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.context.annotation.Fallback;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.SqlParameterValue;
import org.springframework.stereotype.Repository;

@Repository
@Fallback
public class JdbcOrderPaymentAdapter implements OrderPaymentPort {

    private static final String FIND_PENDING_QR_ORDER_BY_USER_SQL = """
        SELECT id
        FROM orders
        WHERE user_id = ?
          AND payment_method = 'QR'
          AND status = 'PENDING'
        LIMIT 1
        """;

    private static final String EXISTS_TRANSFER_CODE_SQL = """
        SELECT EXISTS (
            SELECT 1
            FROM orders
            WHERE transfer_code = ?
        )
        """;

    private static final String LOCK_ORDER_SQL = """
        SELECT id, order_code, user_id, status, payment_method, payment_status,
               total_due, transfer_code, created_at, pay_by, hold_until, reported_at
        FROM orders
        WHERE id = ?
        FOR UPDATE
        """;

    private static final String TRY_LOCK_OVERDUE_QR_ORDER_SQL = """
        SELECT id, order_code, user_id, status, payment_method, payment_status,
               total_due, transfer_code, created_at, pay_by, hold_until, reported_at
        FROM orders
        WHERE id = ?
          AND payment_method = 'QR'
          AND status = 'PENDING'
        FOR UPDATE SKIP LOCKED
        """;

    private static final String LOCK_VARIANTS_SQL = """
        SELECT v.id
        FROM product_variants v
        JOIN order_items i ON i.variant_id = v.id
        WHERE i.order_id = ?
        ORDER BY v.id
        FOR UPDATE OF v
        """;

    private static final String FIND_OVERDUE_PENDING_QR_ORDER_IDS_SQL = """
        SELECT id
        FROM orders
        WHERE payment_method = 'QR'
          AND status = 'PENDING'
          AND hold_until <= ?
        ORDER BY hold_until ASC, id ASC
        """;

    private static final String MARK_REPORTED_SQL = """
        UPDATE orders
        SET reported_at = ?, payment_status = 'PENDING_VERIFICATION'
        WHERE id = ?
          AND payment_method = 'QR'
          AND status = 'PENDING'
          AND payment_status = 'UNPAID'
          AND reported_at IS NULL
        """;

    private static final String MARK_REVIEW_REQUIRED_SQL = """
        UPDATE orders
        SET payment_status = 'REVIEW_REQUIRED'
        WHERE id = ?
          AND payment_method = 'QR'
          AND status = 'PENDING'
          AND payment_status <> 'REVIEW_REQUIRED'
        """;

    private static final String CONFIRM_QR_ORDER_PAID_SQL = """
        UPDATE orders
        SET status = 'CONFIRMED', payment_status = 'PAID', paid_at = ?
        WHERE id = ?
          AND payment_method = 'QR'
          AND status = 'PENDING'
        """;

    private static final String INSERT_CONFIRMED_HISTORY_SQL = """
        INSERT INTO order_status_history (order_id, status, actor_id, reason, changed_at)
        VALUES (?, 'CONFIRMED', ?, ?, ?)
        """;

    private static final String EXPIRE_QR_ORDER_SQL = """
        UPDATE orders
        SET status = 'CANCELLED', payment_status = 'EXPIRED', cancel_reason = ?
        WHERE id = ?
          AND payment_method = 'QR'
          AND status = 'PENDING'
        """;

    private static final String INSERT_CANCELLED_HISTORY_SQL = """
        INSERT INTO order_status_history (order_id, status, actor_id, reason, changed_at)
        VALUES (?, 'CANCELLED', ?, ?, ?)
        """;

    private static final String FIND_ORDER_PAYMENT_DETAIL_SQL = """
        SELECT o.id, o.order_code, o.user_id, o.status, o.payment_method, o.payment_status,
               o.transfer_code, o.total_due, o.created_at, o.pay_by, o.hold_until, o.reported_at,
               o.paid_at, o.cancel_reason,
               COALESCE(m.received, 0) AS received,
               COALESCE(m.refund_pending, 0) AS refund_pending,
               COALESCE(m.refunded, 0) AS refunded,
               COALESCE(m.collect_on_delivery, 0) AS collect_on_delivery
        FROM orders o
        LEFT JOIN order_money m ON m.order_id = o.id
        WHERE o.id = ?
        """;

    private static final String FIND_ORDER_ITEMS_BY_ORDER_ID_SQL = """
        SELECT id, order_id, variant_id, sku, product_name, quantity, unit_price, line_total
        FROM order_items
        WHERE order_id = ?
        ORDER BY id ASC
        """;

    private static final RowMapper<LockedQrOrder> LOCKED_QR_ORDER_MAPPER = (rs, rowNum) -> new LockedQrOrder(
        rs.getLong("id"),
        rs.getString("order_code"),
        rs.getLong("user_id"),
        rs.getString("status"),
        rs.getString("payment_method"),
        rs.getString("payment_status"),
        rs.getLong("total_due"),
        rs.getString("transfer_code"),
        readInstant(rs, "created_at"),
        readInstant(rs, "pay_by"),
        readInstant(rs, "hold_until"),
        readInstant(rs, "reported_at")
    );

    private static final RowMapper<OrderPaymentDetailView> ORDER_DETAIL_MAPPER = (rs, rowNum) -> {
        long totalDue = rs.getLong("total_due");
        OrderPaymentDetailView.OrderMoneyView money = new OrderPaymentDetailView.OrderMoneyView(
            totalDue,
            rs.getLong("received"),
            rs.getLong("refund_pending"),
            rs.getLong("refunded"),
            rs.getLong("collect_on_delivery")
        );
        return new OrderPaymentDetailView(
            rs.getLong("id"),
            rs.getString("order_code"),
            rs.getLong("user_id"),
            rs.getString("status"),
            rs.getString("payment_method"),
            rs.getString("payment_status"),
            rs.getString("transfer_code"),
            totalDue,
            readInstant(rs, "created_at"),
            readInstant(rs, "pay_by"),
            readInstant(rs, "hold_until"),
            readInstant(rs, "reported_at"),
            readInstant(rs, "paid_at"),
            rs.getString("cancel_reason"),
            money,
            List.of()
        );
    };

    private static final RowMapper<QrOrderQueueItem> QR_QUEUE_MAPPER = (rs, rowNum) -> {
        long totalDue = rs.getLong("total_due");
        OrderPaymentDetailView.OrderMoneyView money = new OrderPaymentDetailView.OrderMoneyView(
            totalDue,
            rs.getLong("received"),
            rs.getLong("refund_pending"),
            rs.getLong("refunded"),
            rs.getLong("collect_on_delivery")
        );
        return new QrOrderQueueItem(
            rs.getLong("id"),
            rs.getString("order_code"),
            rs.getLong("user_id"),
            rs.getString("status"),
            rs.getString("payment_status"),
            rs.getString("transfer_code"),
            totalDue,
            readInstant(rs, "created_at"),
            readInstant(rs, "pay_by"),
            readInstant(rs, "hold_until"),
            readInstant(rs, "reported_at"),
            money,
            List.of()
        );
    };

    private static final RowMapper<OrderItemRow> ORDER_ITEM_ROW_MAPPER = (rs, rowNum) -> new OrderItemRow(
        rs.getLong("order_id"),
        new OrderPaymentDetailView.OrderItemView(
            rs.getLong("id"),
            rs.getLong("variant_id"),
            rs.getString("sku"),
            rs.getString("product_name"),
            rs.getInt("quantity"),
            rs.getLong("unit_price"),
            rs.getLong("line_total")
        )
    );

    private final JdbcTemplate jdbcTemplate;

    public JdbcOrderPaymentAdapter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public Optional<Long> findPendingQrOrderIdByUser(Long userId) {
        List<Long> ids = jdbcTemplate.query(
            FIND_PENDING_QR_ORDER_BY_USER_SQL,
            (rs, rowNum) -> rs.getLong("id"),
            userId
        );
        return ids.stream().findFirst();
    }

    @Override
    public boolean existsTransferCode(String transferCode) {
        Boolean exists = jdbcTemplate.queryForObject(EXISTS_TRANSFER_CODE_SQL, Boolean.class, transferCode);
        return Boolean.TRUE.equals(exists);
    }

    @Override
    public Optional<LockedQrOrder> lockOrderAndVariants(Long orderId) {
        List<LockedQrOrder> orders = jdbcTemplate.query(LOCK_ORDER_SQL, LOCKED_QR_ORDER_MAPPER, orderId);
        if (orders.isEmpty()) {
            return Optional.empty();
        }
        lockOrderVariants(orderId);
        return Optional.of(orders.getFirst());
    }

    @Override
    public List<Long> findOverduePendingQrOrderIds(Instant asOf) {
        return jdbcTemplate.query(
            FIND_OVERDUE_PENDING_QR_ORDER_IDS_SQL,
            (rs, rowNum) -> rs.getLong("id"),
            toOffsetDateTime(asOf)
        );
    }

    @Override
    public Optional<LockedQrOrder> tryLockOverdueQrOrderAndVariants(Long orderId) {
        List<LockedQrOrder> orders = jdbcTemplate.query(
            TRY_LOCK_OVERDUE_QR_ORDER_SQL,
            LOCKED_QR_ORDER_MAPPER,
            orderId
        );
        if (orders.isEmpty()) {
            return Optional.empty();
        }
        lockOrderVariants(orderId);
        return Optional.of(orders.getFirst());
    }

    @Override
    public void markReported(Long orderId, Instant reportedAt) {
        jdbcTemplate.update(MARK_REPORTED_SQL, toOffsetDateTime(reportedAt), orderId);
    }

    @Override
    public void markReviewRequired(Long orderId) {
        jdbcTemplate.update(MARK_REVIEW_REQUIRED_SQL, orderId);
    }

    @Override
    public void confirmQrOrderPaid(Long orderId, Instant paidAt, Long adminId, String reason) {
        OffsetDateTime paidAtUtc = toOffsetDateTime(paidAt);
        int updated = jdbcTemplate.update(CONFIRM_QR_ORDER_PAID_SQL, paidAtUtc, orderId);
        if (updated != 1) {
            throw new AppException(
                HttpStatus.CONFLICT,
                "ORDER_STATE_CONFLICT",
                "Đơn hàng không còn ở trạng thái chờ thanh toán QR để xác nhận."
            );
        }
        jdbcTemplate.update(INSERT_CONFIRMED_HISTORY_SQL, orderId, adminId, reason, paidAtUtc);
    }

    @Override
    public void expireQrOrder(Long orderId, Instant expiredAt, Long actorId, String reason) {
        OffsetDateTime expiredAtUtc = toOffsetDateTime(expiredAt);
        int updated = jdbcTemplate.update(EXPIRE_QR_ORDER_SQL, reason, orderId);
        if (updated != 1) {
            throw new AppException(
                HttpStatus.CONFLICT,
                "ORDER_STATE_CONFLICT",
                "Đơn hàng không còn ở trạng thái chờ thanh toán QR để hủy quá hạn."
            );
        }
        jdbcTemplate.update(
            INSERT_CANCELLED_HISTORY_SQL,
            orderId,
            new SqlParameterValue(Types.BIGINT, actorId),
            reason,
            expiredAtUtc
        );
    }

    @Override
    public Optional<OrderPaymentDetailView> findOrderPaymentDetail(Long orderId) {
        List<OrderPaymentDetailView> rows = jdbcTemplate.query(
            FIND_ORDER_PAYMENT_DETAIL_SQL,
            ORDER_DETAIL_MAPPER,
            orderId
        );
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        OrderPaymentDetailView header = rows.getFirst();
        List<OrderPaymentDetailView.OrderItemView> items = jdbcTemplate.query(
            FIND_ORDER_ITEMS_BY_ORDER_ID_SQL,
            ORDER_ITEM_ROW_MAPPER,
            orderId
        ).stream().map(OrderItemRow::item).toList();
        return Optional.of(new OrderPaymentDetailView(
            header.orderId(),
            header.orderCode(),
            header.userId(),
            header.status(),
            header.paymentMethod(),
            header.paymentStatus(),
            header.transferCode(),
            header.totalDue(),
            header.createdAt(),
            header.payBy(),
            header.holdUntil(),
            header.reportedAt(),
            header.paidAt(),
            header.cancelReason(),
            header.money(),
            items
        ));
    }

    @Override
    public List<QrOrderQueueItem> listQrOrdersQueue(String statusFilter, String paymentStatusFilter) {
        StringBuilder sql = new StringBuilder("""
            SELECT o.id, o.order_code, o.user_id, o.status, o.payment_status,
                   o.transfer_code, o.total_due, o.created_at, o.pay_by, o.hold_until, o.reported_at,
                   COALESCE(m.received, 0) AS received,
                   COALESCE(m.refund_pending, 0) AS refund_pending,
                   COALESCE(m.refunded, 0) AS refunded,
                   COALESCE(m.collect_on_delivery, 0) AS collect_on_delivery
            FROM orders o
            LEFT JOIN order_money m ON m.order_id = o.id
            WHERE o.payment_method = 'QR'
            """);
        List<Object> params = new ArrayList<>();
        if (statusFilter != null && !statusFilter.isBlank()) {
            sql.append(" AND o.status = ?");
            params.add(statusFilter.trim());
        }
        if (paymentStatusFilter != null && !paymentStatusFilter.isBlank()) {
            sql.append(" AND o.payment_status = ?");
            params.add(paymentStatusFilter.trim());
        }
        sql.append("""
             ORDER BY CASE WHEN o.status = 'PENDING' THEN 0 ELSE 1 END,
                      CASE WHEN o.status = 'PENDING' THEN o.hold_until END ASC NULLS LAST,
                      o.created_at DESC,
                      o.id DESC
            """);

        List<QrOrderQueueItem> headers = jdbcTemplate.query(sql.toString(), QR_QUEUE_MAPPER, params.toArray());
        if (headers.isEmpty()) {
            return List.of();
        }

        List<Long> orderIds = headers.stream().map(QrOrderQueueItem::orderId).toList();
        String placeholders = String.join(",", Collections.nCopies(orderIds.size(), "?"));
        String itemsSql = """
            SELECT id, order_id, variant_id, sku, product_name, quantity, unit_price, line_total
            FROM order_items
            WHERE order_id IN (%s)
            ORDER BY order_id ASC, id ASC
            """.formatted(placeholders);

        List<OrderItemRow> itemRows = jdbcTemplate.query(itemsSql, ORDER_ITEM_ROW_MAPPER, orderIds.toArray());
        Map<Long, List<OrderPaymentDetailView.OrderItemView>> itemsByOrderId = new LinkedHashMap<>();
        for (OrderItemRow row : itemRows) {
            itemsByOrderId.computeIfAbsent(row.orderId(), ignored -> new ArrayList<>()).add(row.item());
        }

        List<QrOrderQueueItem> result = new ArrayList<>(headers.size());
        for (QrOrderQueueItem header : headers) {
            result.add(new QrOrderQueueItem(
                header.orderId(),
                header.orderCode(),
                header.userId(),
                header.status(),
                header.paymentStatus(),
                header.transferCode(),
                header.totalDue(),
                header.createdAt(),
                header.payBy(),
                header.holdUntil(),
                header.reportedAt(),
                header.money(),
                itemsByOrderId.getOrDefault(header.orderId(), List.of())
            ));
        }
        return result;
    }

    private void lockOrderVariants(Long orderId) {
        jdbcTemplate.query(LOCK_VARIANTS_SQL, (rs, rowNum) -> rs.getLong("id"), orderId);
    }

    private static OffsetDateTime toOffsetDateTime(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }

    private static Instant readInstant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }

    private record OrderItemRow(Long orderId, OrderPaymentDetailView.OrderItemView item) {
    }
}
