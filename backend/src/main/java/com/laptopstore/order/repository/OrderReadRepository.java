package com.laptopstore.order.repository;

import com.laptopstore.order.entity.OrderStatus;
import com.laptopstore.order.entity.PaymentMethod;
import com.laptopstore.order.port.LockedOrderPaymentView;
import com.laptopstore.order.port.OrderPaymentDetailProjection;
import com.laptopstore.order.port.QrOrderQueueProjection;
import java.sql.Array;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class OrderReadRepository {

    private static final RowMapper<WarrantyRow> WARRANTY_ROW_MAPPER = (rs, rowNum) -> new WarrantyRow(
        rs.getLong("order_item_id"),
        rs.getLong("order_id"),
        rs.getString("order_code"),
        rs.getLong("user_id"),
        rs.getLong("variant_id"),
        rs.getString("sku"),
        rs.getString("product_name"),
        rs.getString("configuration"),
        rs.getInt("quantity"),
        rs.getInt("warranty_months"),
        rs.getObject("starts_on", LocalDate.class),
        rs.getObject("expires_on", LocalDate.class)
    );

    private static final RowMapper<LockedOrderPaymentView> LOCKED_PAYMENT_VIEW_MAPPER = (rs, rowNum) ->
        new LockedOrderPaymentView(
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

    private static final RowMapper<OrderItemRow> ORDER_ITEM_PROJECTION_MAPPER = (rs, rowNum) -> new OrderItemRow(
        rs.getLong("order_id"),
        new OrderPaymentDetailProjection.OrderItemProjection(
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

    public OrderReadRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<Long> listAdminOrderIds(OrderStatus statusFilter, PaymentMethod paymentMethodFilter, String keyword) {
        StringBuilder sql = new StringBuilder("""
            SELECT o.id
            FROM orders o
            WHERE 1 = 1
            """);
        List<Object> params = new ArrayList<>();
        if (statusFilter != null) {
            sql.append(" AND o.status = ?");
            params.add(statusFilter.name());
        }
        if (paymentMethodFilter != null) {
            sql.append(" AND o.payment_method = ?");
            params.add(paymentMethodFilter.name());
        }
        if (keyword != null && !keyword.isBlank()) {
            String like = "%" + keyword.trim() + "%";
            sql.append("""
                 AND (
                    o.order_code ILIKE ?
                    OR o.phone ILIKE ?
                    OR o.recipient ILIKE ?
                    OR EXISTS (
                        SELECT 1 FROM order_items oi
                        WHERE oi.order_id = o.id AND oi.sku ILIKE ?
                    )
                 )
                """);
            params.add(like);
            params.add(like);
            params.add(like);
            params.add(like);
        }
        sql.append("""
             ORDER BY CASE o.status
                        WHEN 'PENDING' THEN 0
                        WHEN 'RETURNING' THEN 1
                        WHEN 'CONFIRMED' THEN 2
                        ELSE 3
                      END ASC,
                      CASE WHEN o.status IN ('PENDING', 'RETURNING', 'CONFIRMED') THEN o.created_at END ASC NULLS LAST,
                      o.created_at DESC,
                      o.id DESC
            """);

        return jdbcTemplate.query(sql.toString(), (rs, rowNum) -> rs.getLong("id"), params.toArray());
    }

    public Map<Long, MoneyRow> findOrderMoneyByOrderIds(Collection<Long> orderIds) {
        if (orderIds == null || orderIds.isEmpty()) {
            return Map.of();
        }
        Long[] ids = orderIds.toArray(Long[]::new);
        return jdbcTemplate.execute((ConnectionCallback<Map<Long, MoneyRow>>) con -> {
            Array arr = con.createArrayOf("bigint", ids);
            try (PreparedStatement stmt = con.prepareStatement(
                """
                SELECT order_id, total_due, received, refund_pending, refunded, collect_on_delivery
                FROM order_money
                WHERE order_id = ANY(?::bigint[])
                """
            )) {
                stmt.setArray(1, arr);
                try (ResultSet rs = stmt.executeQuery()) {
                    Map<Long, MoneyRow> map = new LinkedHashMap<>();
                    while (rs.next()) {
                        long id = rs.getLong("order_id");
                        map.put(id, new MoneyRow(
                            id,
                            rs.getLong("total_due"),
                            rs.getLong("received"),
                            rs.getLong("refund_pending"),
                            rs.getLong("refunded"),
                            rs.getLong("collect_on_delivery")
                        ));
                    }
                    return map;
                }
            } finally {
                arr.free();
            }
        });
    }

    public Map<Long, String> findUserFullNamesByIds(Collection<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        Long[] ids = userIds.toArray(Long[]::new);
        return jdbcTemplate.execute((ConnectionCallback<Map<Long, String>>) con -> {
            Array arr = con.createArrayOf("bigint", ids);
            try (PreparedStatement stmt = con.prepareStatement(
                "SELECT id, full_name FROM users WHERE id = ANY(?::bigint[])"
            )) {
                stmt.setArray(1, arr);
                try (ResultSet rs = stmt.executeQuery()) {
                    Map<Long, String> map = new LinkedHashMap<>();
                    while (rs.next()) {
                        map.put(rs.getLong("id"), rs.getString("full_name"));
                    }
                    return map;
                }
            } finally {
                arr.free();
            }
        });
    }

    public Map<Long, Long> findProductIdsByVariantIds(Collection<Long> variantIds) {
        if (variantIds == null || variantIds.isEmpty()) {
            return Map.of();
        }
        Long[] ids = variantIds.toArray(Long[]::new);
        return jdbcTemplate.execute((ConnectionCallback<Map<Long, Long>>) con -> {
            Array arr = con.createArrayOf("bigint", ids);
            try (PreparedStatement stmt = con.prepareStatement(
                "SELECT id, product_id FROM product_variants WHERE id = ANY(?::bigint[])"
            )) {
                stmt.setArray(1, arr);
                try (ResultSet rs = stmt.executeQuery()) {
                    Map<Long, Long> map = new LinkedHashMap<>();
                    while (rs.next()) {
                        map.put(rs.getLong("id"), rs.getLong("product_id"));
                    }
                    return map;
                }
            } finally {
                arr.free();
            }
        });
    }

    public List<WarrantyRow> findWarrantiesByOrderId(Long orderId) {
        return jdbcTemplate.query(
            """
            SELECT w.order_item_id, i.order_id, w.order_code, w.user_id, i.variant_id,
                   w.sku, w.product_name, i.configuration, i.quantity, w.warranty_months,
                   w.starts_on, w.expires_on
            FROM order_warranties w
            JOIN order_items i ON i.id = w.order_item_id
            WHERE i.order_id = ?
            ORDER BY i.id ASC
            """,
            WARRANTY_ROW_MAPPER,
            orderId
        );
    }

    public List<WarrantyRow> findWarrantiesByUserId(Long userId) {
        return jdbcTemplate.query(
            """
            SELECT w.order_item_id, i.order_id, w.order_code, w.user_id, i.variant_id,
                   w.sku, w.product_name, i.configuration, i.quantity, w.warranty_months,
                   w.starts_on, w.expires_on
            FROM order_warranties w
            JOIN order_items i ON i.id = w.order_item_id
            WHERE w.user_id = ?
            ORDER BY w.starts_on DESC, i.id ASC
            """,
            WARRANTY_ROW_MAPPER,
            userId
        );
    }

    public List<WarrantyRow> findAdminWarranties(String orderCode, String sku) {
        StringBuilder sql = new StringBuilder("""
            SELECT w.order_item_id, i.order_id, w.order_code, w.user_id, i.variant_id,
                   w.sku, w.product_name, i.configuration, i.quantity, w.warranty_months,
                   w.starts_on, w.expires_on
            FROM order_warranties w
            JOIN order_items i ON i.id = w.order_item_id
            WHERE 1 = 1
            """);
        List<Object> params = new ArrayList<>();
        if (orderCode != null && !orderCode.isBlank()) {
            sql.append(" AND w.order_code ILIKE ?");
            params.add("%" + orderCode.trim() + "%");
        }
        if (sku != null && !sku.isBlank()) {
            sql.append(" AND w.sku ILIKE ?");
            params.add("%" + sku.trim() + "%");
        }
        sql.append(" ORDER BY w.starts_on DESC, i.id ASC");
        return jdbcTemplate.query(sql.toString(), WARRANTY_ROW_MAPPER, params.toArray());
    }

    // --- Các truy vấn phục vụ TV4 (OrderPaymentFacade) ---

    public Optional<Long> findPendingQrOrderIdByUser(Long userId) {
        List<Long> ids = jdbcTemplate.query(
            """
            SELECT id
            FROM orders
            WHERE user_id = ?
              AND payment_method = 'QR'
              AND status = 'PENDING'
            LIMIT 1
            """,
            (rs, rowNum) -> rs.getLong("id"),
            userId
        );
        return ids.isEmpty() ? Optional.empty() : Optional.of(ids.getFirst());
    }

    public List<Long> findOverduePendingQrOrderIds(Instant asOf) {
        return jdbcTemplate.query(
            """
            SELECT id
            FROM orders
            WHERE payment_method = 'QR'
              AND status = 'PENDING'
              AND hold_until <= ?
            ORDER BY hold_until ASC, id ASC
            """,
            (rs, rowNum) -> rs.getLong("id"),
            toOffsetDateTime(asOf)
        );
    }

    public Optional<LockedOrderPaymentView> lockOrderAndVariants(Long orderId) {
        List<LockedOrderPaymentView> rows = jdbcTemplate.query(
            """
            SELECT id, order_code, user_id, status, payment_method, payment_status,
                   total_due, transfer_code, created_at, pay_by, hold_until, reported_at
            FROM orders
            WHERE id = ?
            FOR UPDATE
            """,
            LOCKED_PAYMENT_VIEW_MAPPER,
            orderId
        );
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        lockOrderVariants(orderId);
        return Optional.of(rows.getFirst());
    }

    public Optional<LockedOrderPaymentView> tryLockOverdueQrOrderAndVariants(Long orderId) {
        List<LockedOrderPaymentView> rows = jdbcTemplate.query(
            """
            SELECT id, order_code, user_id, status, payment_method, payment_status,
                   total_due, transfer_code, created_at, pay_by, hold_until, reported_at
            FROM orders
            WHERE id = ?
              AND payment_method = 'QR'
              AND status = 'PENDING'
            FOR UPDATE SKIP LOCKED
            """,
            LOCKED_PAYMENT_VIEW_MAPPER,
            orderId
        );
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        lockOrderVariants(orderId);
        return Optional.of(rows.getFirst());
    }

    public Optional<OrderPaymentDetailProjection> findOrderPaymentDetail(Long orderId) {
        List<OrderPaymentDetailProjection> rows = jdbcTemplate.query(
            """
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
            """,
            (rs, rowNum) -> new OrderPaymentDetailProjection(
                rs.getLong("id"),
                rs.getString("order_code"),
                rs.getLong("user_id"),
                rs.getString("status"),
                rs.getString("payment_method"),
                rs.getString("payment_status"),
                rs.getString("transfer_code"),
                rs.getLong("total_due"),
                readInstant(rs, "created_at"),
                readInstant(rs, "pay_by"),
                readInstant(rs, "hold_until"),
                readInstant(rs, "reported_at"),
                readInstant(rs, "paid_at"),
                rs.getString("cancel_reason"),
                new OrderPaymentDetailProjection.OrderMoneyProjection(
                    rs.getLong("total_due"),
                    rs.getLong("received"),
                    rs.getLong("refund_pending"),
                    rs.getLong("refunded"),
                    rs.getLong("collect_on_delivery")
                ),
                List.of()
            ),
            orderId
        );
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        OrderPaymentDetailProjection header = rows.getFirst();
        List<OrderPaymentDetailProjection.OrderItemProjection> items = jdbcTemplate.query(
            """
            SELECT id, order_id, variant_id, sku, product_name, quantity, unit_price, line_total
            FROM order_items
            WHERE order_id = ?
            ORDER BY id ASC
            """,
            ORDER_ITEM_PROJECTION_MAPPER,
            orderId
        ).stream().map(OrderItemRow::item).toList();

        return Optional.of(new OrderPaymentDetailProjection(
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

    public List<QrOrderQueueProjection> listQrOrdersQueue(String statusFilter, String paymentStatusFilter) {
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

        List<QrOrderQueueProjection> headers = jdbcTemplate.query(
            sql.toString(),
            (rs, rowNum) -> new QrOrderQueueProjection(
                rs.getLong("id"),
                rs.getString("order_code"),
                rs.getLong("user_id"),
                rs.getString("status"),
                rs.getString("payment_status"),
                rs.getString("transfer_code"),
                rs.getLong("total_due"),
                readInstant(rs, "created_at"),
                readInstant(rs, "pay_by"),
                readInstant(rs, "hold_until"),
                readInstant(rs, "reported_at"),
                new OrderPaymentDetailProjection.OrderMoneyProjection(
                    rs.getLong("total_due"),
                    rs.getLong("received"),
                    rs.getLong("refund_pending"),
                    rs.getLong("refunded"),
                    rs.getLong("collect_on_delivery")
                ),
                List.of()
            ),
            params.toArray()
        );
        if (headers.isEmpty()) {
            return List.of();
        }

        List<Long> orderIds = headers.stream().map(QrOrderQueueProjection::orderId).toList();
        String placeholders = String.join(",", Collections.nCopies(orderIds.size(), "?"));
        String itemsSql = """
            SELECT id, order_id, variant_id, sku, product_name, quantity, unit_price, line_total
            FROM order_items
            WHERE order_id IN (%s)
            ORDER BY order_id ASC, id ASC
            """.formatted(placeholders);

        List<OrderItemRow> itemRows = jdbcTemplate.query(itemsSql, ORDER_ITEM_PROJECTION_MAPPER, orderIds.toArray());
        Map<Long, List<OrderPaymentDetailProjection.OrderItemProjection>> itemsByOrderId = new LinkedHashMap<>();
        for (OrderItemRow row : itemRows) {
            itemsByOrderId.computeIfAbsent(row.orderId(), ignored -> new ArrayList<>()).add(row.item());
        }

        List<QrOrderQueueProjection> result = new ArrayList<>(headers.size());
        for (QrOrderQueueProjection header : headers) {
            result.add(new QrOrderQueueProjection(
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
        jdbcTemplate.query(
            """
            SELECT v.id
            FROM product_variants v
            JOIN order_items i ON i.variant_id = v.id
            WHERE i.order_id = ?
            ORDER BY v.id
            FOR UPDATE OF v
            """,
            (rs, rowNum) -> rs.getLong("id"),
            orderId
        );
    }

    private static OffsetDateTime toOffsetDateTime(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }

    private static Instant readInstant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }

    public record MoneyRow(
        long orderId,
        long totalDue,
        long received,
        long refundPending,
        long refunded,
        long collectOnDelivery
    ) {
    }

    public record WarrantyRow(
        long orderItemId,
        long orderId,
        String orderCode,
        long userId,
        long variantId,
        String sku,
        String productName,
        String configuration,
        int quantity,
        int warrantyMonths,
        LocalDate startsOn,
        LocalDate expiresOn
    ) {
    }

    private record OrderItemRow(Long orderId, OrderPaymentDetailProjection.OrderItemProjection item) {
    }
}
