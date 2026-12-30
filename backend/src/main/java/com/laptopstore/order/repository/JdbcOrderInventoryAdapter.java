package com.laptopstore.order.repository;

import com.laptopstore.common.exception.AppException;
import com.laptopstore.inventory.exception.InventoryErrorCode;
import com.laptopstore.order.exception.OrderErrorCode;
import com.laptopstore.order.port.OrderInventoryPort;
import com.laptopstore.order.port.ReturnStockLineCommand;
import java.sql.Array;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import org.springframework.context.annotation.Fallback;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Adapter JDBC mặc định cho {@link OrderInventoryPort} khi TV3 chạy độc lập trên main.
 * Khi tích hợp cùng TV5 (inventory), một adapter ủy quyền sang {@code InventoryService}
 * sẽ tự động thay thế bean {@code @Fallback} này.
 */
@Repository
@Fallback
public class JdbcOrderInventoryAdapter implements OrderInventoryPort {

    private final JdbcTemplate jdbcTemplate;

    public JdbcOrderInventoryAdapter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void lockVariantsAscending(Collection<Long> variantIds) {
        if (variantIds == null || variantIds.isEmpty()) {
            return;
        }
        Long[] sortedIds = new TreeSet<>(variantIds).toArray(Long[]::new);
        jdbcTemplate.execute((ConnectionCallback<List<Long>>) con -> {
            Array arr = con.createArrayOf("bigint", sortedIds);
            try (PreparedStatement stmt = con.prepareStatement(
                "SELECT id FROM product_variants WHERE id = ANY(?::bigint[]) ORDER BY id FOR UPDATE"
            )) {
                stmt.setArray(1, arr);
                try (ResultSet rs = stmt.executeQuery()) {
                    List<Long> locked = new ArrayList<>();
                    while (rs.next()) {
                        locked.add(rs.getLong("id"));
                    }
                    return locked;
                }
            } finally {
                arr.free();
            }
        });
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void requireStock(Map<Long, Integer> variantQuantities) {
        TreeMap<Long, Integer> sorted = validatePositiveQtyMap(variantQuantities, InventoryErrorCode.INVALID_STOCK_REQUEST);
        Long[] ids = sorted.keySet().toArray(Long[]::new);
        Integer[] qtys = sorted.values().toArray(Integer[]::new);

        // Khóa product_variants theo thứ tự ID tăng dần trước khi kiểm tồn
        Map<Long, VariantLockRow> lockedRows = lockVariantStatesAscending(ids);
        Map<Long, InventoryRow> inventoryRows = loadInventoryByVariantIds(ids);

        Map<String, String> lackingFields = new LinkedHashMap<>();
        for (Map.Entry<Long, Integer> entry : sorted.entrySet()) {
            Long variantId = entry.getKey();
            int needed = entry.getValue();
            VariantLockRow variant = lockedRows.get(variantId);
            if (variant == null) {
                lackingFields.put("SKU#" + variantId, "SKU không tồn tại.");
                continue;
            }
            if (!variant.variantActive() || !variant.productActive()) {
                lackingFields.put(variant.sku(), "Sản phẩm đã ngừng bán.");
                continue;
            }
            InventoryRow inv = inventoryRows.get(variantId);
            long available = inv == null ? 0L : inv.availableQty();
            if (available < needed) {
                lackingFields.put(variant.sku(), "Cần " + needed + ", còn bán " + available + ".");
            }
        }

        if (!lackingFields.isEmpty()) {
            throw new AppException(InventoryErrorCode.STOCK_UNAVAILABLE, lackingFields);
        }

        // Gọi hàm PostgreSQL require_stock làm lớp bảo vệ cuối ở DB
        try {
            jdbcTemplate.execute((ConnectionCallback<Void>) con -> {
                Array idArr = con.createArrayOf("bigint", ids);
                Array qtyArr = con.createArrayOf("integer", qtys);
                try (PreparedStatement stmt = con.prepareStatement("SELECT require_stock(?::bigint[], ?::integer[])")) {
                    stmt.setArray(1, idArr);
                    stmt.setArray(2, qtyArr);
                    stmt.execute();
                    return null;
                } finally {
                    idArr.free();
                    qtyArr.free();
                }
            });
        } catch (DataAccessException ex) {
            String msg = NestedExceptionUtils.getMostSpecificCause(ex).getMessage();
            if (msg != null && msg.contains("STOCK_UNAVAILABLE")) {
                throw new AppException(InventoryErrorCode.STOCK_UNAVAILABLE, ex);
            }
            if (msg != null && msg.contains("INVALID_STOCK_REQUEST")) {
                throw new AppException(InventoryErrorCode.INVALID_STOCK_REQUEST, ex);
            }
            throw ex;
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void exportForOrder(Long orderId, Map<Long, Integer> variantQuantities, Long actorId, String reason) {
        if (orderId == null || actorId == null) {
            throw new AppException(InventoryErrorCode.INVALID_EXPORT_REQUEST);
        }
        TreeMap<Long, Integer> sorted = validatePositiveQtyMap(variantQuantities, InventoryErrorCode.INVALID_EXPORT_REQUEST);
        Long[] ids = sorted.keySet().toArray(Long[]::new);

        lockVariantsAscending(sorted.keySet());

        for (Long variantId : sorted.keySet()) {
            Boolean exists = jdbcTemplate.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM stock_movements WHERE order_id = ? AND variant_id = ? AND kind = 'EXPORT')",
                Boolean.class,
                orderId,
                variantId
            );
            if (Boolean.TRUE.equals(exists)) {
                throw new AppException(InventoryErrorCode.EXPORT_ALREADY_RECORDED);
            }
        }

        Map<Long, InventoryRow> invMap = loadInventoryByVariantIds(ids);
        for (Map.Entry<Long, Integer> entry : sorted.entrySet()) {
            InventoryRow inv = invMap.get(entry.getKey());
            long onHand = inv == null ? 0L : inv.onHand();
            if (onHand < entry.getValue()) {
                String skuLabel = inv == null ? ("SKU#" + entry.getKey()) : inv.sku();
                throw InventoryErrorCode.INSUFFICIENT_ON_HAND.forField(
                    skuLabel,
                    "Trong kho còn " + onHand + ", cần xuất " + entry.getValue() + "."
                );
            }
        }

        String normalizedReason = (reason == null || reason.isBlank()) ? "Xuất kho bàn giao đơn #" + orderId : reason.trim();
        for (Map.Entry<Long, Integer> entry : sorted.entrySet()) {
            try {
                jdbcTemplate.update(
                    """
                    INSERT INTO stock_movements (variant_id, kind, delta, damaged_qty, order_id, reason, actor_id)
                    VALUES (?, 'EXPORT', ?, 0, ?, ?, ?)
                    """,
                    entry.getKey(),
                    -entry.getValue(),
                    orderId,
                    normalizedReason,
                    actorId
                );
            } catch (DataIntegrityViolationException ex) {
                if (isStockMovementDuplicate(ex)) {
                    throw new AppException(InventoryErrorCode.EXPORT_ALREADY_RECORDED, ex);
                }
                throw ex;
            }
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void returnForOrder(Long orderId, List<ReturnStockLineCommand> lines, Long actorId) {
        if (orderId == null || actorId == null || lines == null || lines.isEmpty()) {
            throw new AppException(InventoryErrorCode.INVALID_RETURN_REQUEST);
        }

        TreeMap<Long, ReturnStockLineCommand> byVariant = new TreeMap<>();
        for (ReturnStockLineCommand line : lines) {
            if (line == null || line.variantId() == null) {
                throw new AppException(InventoryErrorCode.INVALID_RETURN_REQUEST);
            }
            if (line.goodQty() < 0 || line.damagedQty() < 0 || (long) line.goodQty() + (long) line.damagedQty() <= 0) {
                throw new AppException(InventoryErrorCode.INVALID_RETURN_REQUEST);
            }
            if (line.damagedQty() > 0 && (line.reason() == null || line.reason().isBlank())) {
                throw InventoryErrorCode.REASON_REQUIRED.forField("reason", "Bắt buộc nhập lý do khi có máy hoàn bị lỗi.");
            }
            if (byVariant.put(line.variantId(), line) != null) {
                throw new AppException(InventoryErrorCode.INVALID_RETURN_REQUEST);
            }
        }

        lockVariantsAscending(byVariant.keySet());

        for (ReturnStockLineCommand line : byVariant.values()) {
            Boolean alreadyReturned = jdbcTemplate.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM stock_movements WHERE order_id = ? AND variant_id = ? AND kind = 'RETURN')",
                Boolean.class,
                orderId,
                line.variantId()
            );
            if (Boolean.TRUE.equals(alreadyReturned)) {
                throw new AppException(InventoryErrorCode.RETURN_ALREADY_RECORDED);
            }

            List<Integer> exportedDeltas = jdbcTemplate.query(
                "SELECT delta FROM stock_movements WHERE order_id = ? AND variant_id = ? AND kind = 'EXPORT'",
                (rs, rowNum) -> rs.getInt("delta"),
                orderId,
                line.variantId()
            );
            if (exportedDeltas.isEmpty()) {
                throw new AppException(OrderErrorCode.ORDER_ITEM_NOT_EXPORTED);
            }
            long exportedQty = -((long) exportedDeltas.getFirst());
            if ((long) line.goodQty() + (long) line.damagedQty() > exportedQty) {
                throw new AppException(OrderErrorCode.RETURN_EXCEEDS_EXPORTED);
            }

            String reason = (line.reason() == null || line.reason().isBlank()) ? null : line.reason().trim();
            try {
                jdbcTemplate.update(
                    """
                    INSERT INTO stock_movements (variant_id, kind, delta, damaged_qty, order_id, reason, actor_id)
                    VALUES (?, 'RETURN', ?, ?, ?, ?, ?)
                    """,
                    line.variantId(),
                    line.goodQty(),
                    line.damagedQty(),
                    orderId,
                    reason,
                    actorId
                );
            } catch (DataIntegrityViolationException ex) {
                if (isStockMovementDuplicate(ex)) {
                    throw new AppException(InventoryErrorCode.RETURN_ALREADY_RECORDED, ex);
                }
                throw ex;
            }
        }
    }

    private Map<Long, VariantLockRow> lockVariantStatesAscending(Long[] sortedIds) {
        return jdbcTemplate.execute((ConnectionCallback<Map<Long, VariantLockRow>>) con -> {
            Array arr = con.createArrayOf("bigint", sortedIds);
            try (PreparedStatement stmt = con.prepareStatement(
                """
                SELECT v.id, v.sku, v.active AS variant_active, p.active AS product_active
                FROM product_variants v
                JOIN products p ON p.id = v.product_id
                WHERE v.id = ANY(?::bigint[])
                ORDER BY v.id
                FOR UPDATE OF v
                """
            )) {
                stmt.setArray(1, arr);
                try (ResultSet rs = stmt.executeQuery()) {
                    Map<Long, VariantLockRow> result = new LinkedHashMap<>();
                    while (rs.next()) {
                        long id = rs.getLong("id");
                        result.put(id, new VariantLockRow(
                            id,
                            rs.getString("sku"),
                            rs.getBoolean("variant_active"),
                            rs.getBoolean("product_active")
                        ));
                    }
                    return result;
                }
            } finally {
                arr.free();
            }
        });
    }

    private Map<Long, InventoryRow> loadInventoryByVariantIds(Long[] ids) {
        return jdbcTemplate.execute((ConnectionCallback<Map<Long, InventoryRow>>) con -> {
            Array arr = con.createArrayOf("bigint", ids);
            try (PreparedStatement stmt = con.prepareStatement(
                """
                SELECT variant_id, sku, on_hand, temporary_qty, confirmed_qty, available_qty
                FROM sku_inventory
                WHERE variant_id = ANY(?::bigint[])
                """
            )) {
                stmt.setArray(1, arr);
                try (ResultSet rs = stmt.executeQuery()) {
                    Map<Long, InventoryRow> result = new LinkedHashMap<>();
                    while (rs.next()) {
                        long id = rs.getLong("variant_id");
                        result.put(id, new InventoryRow(
                            id,
                            rs.getString("sku"),
                            rs.getLong("on_hand"),
                            rs.getLong("available_qty")
                        ));
                    }
                    return result;
                }
            } finally {
                arr.free();
            }
        });
    }

    private static TreeMap<Long, Integer> validatePositiveQtyMap(Map<Long, Integer> input, InventoryErrorCode errorCode) {
        if (input == null || input.isEmpty()) {
            throw new AppException(errorCode);
        }
        TreeMap<Long, Integer> sorted = new TreeMap<>();
        for (Map.Entry<Long, Integer> entry : input.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null || entry.getValue() <= 0) {
                throw new AppException(errorCode);
            }
            sorted.put(entry.getKey(), entry.getValue());
        }
        return sorted;
    }

    private static boolean isStockMovementDuplicate(DataIntegrityViolationException ex) {
        Throwable cause = NestedExceptionUtils.getMostSpecificCause(ex);
        return cause instanceof java.sql.SQLException sql
            && "23505".equals(sql.getSQLState())
            && sql.getMessage() != null
            && sql.getMessage().contains("stock_movements_order_id_variant_id_kind_key");
    }

    private record VariantLockRow(long id, String sku, boolean variantActive, boolean productActive) {
    }

    private record InventoryRow(long variantId, String sku, long onHand, long availableQty) {
    }
}
