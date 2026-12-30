package com.laptopstore.inventory.repository;

import com.laptopstore.catalog.repository.CatalogReadRepository;
import com.laptopstore.inventory.dto.InventorySkuResponse;
import com.laptopstore.inventory.dto.StockMovementResponse;
import com.laptopstore.inventory.dto.SupplierResponse;
import com.laptopstore.inventory.entity.StockMovementKind;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Array;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;

@Repository
public class InventoryReadRepository {
    private static final String BASE_MOVEMENT_SQL = """
        SELECT m.id, m.variant_id, v.sku, m.kind, m.delta, m.damaged_qty,
               m.supplier_id, sp.code AS supplier_code, m.reference_code,
               m.unit_cost, m.order_id, m.reason, m.actor_id, u.full_name AS actor_name,
               m.created_at
        FROM stock_movements m
        JOIN product_variants v ON v.id = m.variant_id
        LEFT JOIN suppliers sp ON sp.id = m.supplier_id
        JOIN users u ON u.id = m.actor_id
        """;

    private final JdbcTemplate jdbc;

    public InventoryReadRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<SupplierResponse> updateSupplierActive(Long id, boolean active) {
        List<SupplierResponse> rows = jdbc.query(
            """
            UPDATE suppliers
            SET active = ?
            WHERE id = ?
            RETURNING id, code, name, phone, email, address, active
            """,
            (rs, n) -> new SupplierResponse(
                rs.getLong("id"),
                rs.getString("code"),
                rs.getString("name"),
                rs.getString("phone"),
                rs.getString("email"),
                rs.getString("address"),
                rs.getBoolean("active")
            ),
            active, id
        );
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    public void acquireBatchAdvisoryLock(String refCode) {
        jdbc.queryForObject("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))::text", String.class, refCode);
    }

    public record VariantLockState(Long variantId, String sku, boolean variantActive, boolean productActive) {
    }

    public List<Long> lockVariantsForUpdateAscending(Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        Long[] sortedIds = new TreeSet<>(ids).toArray(Long[]::new);
        return jdbc.execute((ConnectionCallback<List<Long>>) con -> {
            Array arr = con.createArrayOf("bigint", sortedIds);
            try (PreparedStatement stmt = con.prepareStatement(
                "SELECT id FROM product_variants WHERE id = ANY(?::bigint[]) ORDER BY id FOR UPDATE"
            )) {
                stmt.setArray(1, arr);
                try (ResultSet rs = stmt.executeQuery()) {
                    List<Long> out = new ArrayList<>();
                    while (rs.next()) {
                        out.add(rs.getLong("id"));
                    }
                    return out;
                }
            } finally {
                arr.free();
            }
        });
    }

    public Map<Long, VariantLockState> lockVariantStatesAscending(Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Map.of();
        }
        Long[] sortedIds = new TreeSet<>(ids).toArray(Long[]::new);
        return jdbc.execute((ConnectionCallback<Map<Long, VariantLockState>>) con -> {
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
                    Map<Long, VariantLockState> out = new LinkedHashMap<>();
                    while (rs.next()) {
                        long id = rs.getLong("id");
                        out.put(id, new VariantLockState(
                            id,
                            rs.getString("sku"),
                            rs.getBoolean("variant_active"),
                            rs.getBoolean("product_active")
                        ));
                    }
                    return out;
                }
            } finally {
                arr.free();
            }
        });
    }

    public Optional<String> lockOrderAndGetStatus(Long orderId) {
        List<String> rows = jdbc.query(
            "SELECT status FROM orders WHERE id = ? FOR UPDATE",
            (rs, n) -> rs.getString("status"),
            orderId
        );
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    public Map<Long, Integer> getOrderItemsByOrderId(Long orderId) {
        Map<Long, Integer> out = new LinkedHashMap<>();
        jdbc.query(
            "SELECT variant_id, quantity FROM order_items WHERE order_id = ? ORDER BY variant_id",
            rs -> {
                out.put(rs.getLong("variant_id"), rs.getInt("quantity"));
            },
            orderId
        );
        return out;
    }

    public void callRequireStock(Long[] ids, Integer[] qtys) {
        jdbc.execute((ConnectionCallback<Void>) con -> {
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
    }

    public List<InventorySkuResponse> listInventorySkus() {
        String sql = """
            SELECT v.id AS variant_id, p.id AS product_id, p.name AS product_name, v.sku,
                   c.brand AS cpu_brand, c.series AS cpu_series, c.model AS cpu_model,
                   v.ram_gb, v.ssd_gb, g.model AS gpu_model, v.color, v.active,
                   coalesce(s.on_hand, 0) AS on_hand,
                   coalesce(s.temporary_qty, 0) AS temporary_qty,
                   coalesce(s.confirmed_qty, 0) AS confirmed_qty,
                   coalesce(s.available_qty, 0) AS available_qty
            FROM product_variants v
            JOIN products p ON p.id = v.product_id
            JOIN cpus c ON c.id = v.cpu_id
            JOIN gpus g ON g.id = v.gpu_id
            LEFT JOIN sku_inventory s ON s.variant_id = v.id
            ORDER BY p.id, v.id
            """;
        return jdbc.query(sql, (rs, n) -> new InventorySkuResponse(
            rs.getLong("variant_id"),
            rs.getLong("product_id"),
            rs.getString("product_name"),
            rs.getString("sku"),
            CatalogReadRepository.formatConfig(
                rs.getString("cpu_brand"), rs.getString("cpu_series"), rs.getString("cpu_model"),
                rs.getInt("ram_gb"), rs.getInt("ssd_gb"), rs.getString("gpu_model"), rs.getString("color")
            ),
            rs.getBoolean("active"),
            rs.getLong("on_hand"),
            rs.getLong("temporary_qty"),
            rs.getLong("confirmed_qty"),
            rs.getLong("available_qty")
        ));
    }

    public List<StockMovementResponse> listMovements(Long variantId, StockMovementKind kind, String refCode) {
        List<String> clauses = new ArrayList<>();
        List<Object> args = new ArrayList<>();
        if (variantId != null) {
            clauses.add("m.variant_id = ?");
            args.add(variantId);
        }
        if (kind != null) {
            clauses.add("m.kind = ?");
            args.add(kind.name());
        }
        if (refCode != null && !refCode.isBlank()) {
            clauses.add("m.reference_code = ?");
            args.add(refCode);
        }
        String where = clauses.isEmpty() ? "" : " WHERE " + String.join(" AND ", clauses);
        return jdbc.query(BASE_MOVEMENT_SQL + where + " ORDER BY m.created_at DESC, m.id DESC", (rs, n) -> mapRow(rs), args.toArray());
    }

    public List<StockMovementResponse> findMovementResponsesByIds(Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        String ph = String.join(",", Collections.nCopies(ids.size(), "?"));
        return jdbc.query(
            BASE_MOVEMENT_SQL + " WHERE m.id IN (" + ph + ") ORDER BY m.variant_id, m.id",
            (rs, n) -> mapRow(rs),
            ids.toArray()
        );
    }

    private StockMovementResponse mapRow(ResultSet rs) throws SQLException {
        Timestamp ts = rs.getTimestamp("created_at");
        return new StockMovementResponse(
            rs.getLong("id"),
            rs.getLong("variant_id"),
            rs.getString("sku"),
            StockMovementKind.valueOf(rs.getString("kind")),
            rs.getInt("delta"),
            rs.getInt("damaged_qty"),
            rs.getObject("supplier_id", Long.class),
            rs.getString("supplier_code"),
            rs.getString("reference_code"),
            rs.getObject("unit_cost", Long.class),
            rs.getObject("order_id", Long.class),
            rs.getString("reason"),
            rs.getLong("actor_id"),
            rs.getString("actor_name"),
            ts == null ? null : ts.toInstant()
        );
    }
}
