package com.laptopstore.cart.repository;

import com.laptopstore.cart.dto.CartLineResponse;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class CartRepository {
    public static final long MAX_SAFE_MONEY = 9007199254740991L;
    public record StoredLine(Long id, Long variantId, int quantity) {}
    private final JdbcTemplate jdbc;
    private static final String READ = """
        SELECT ci.id, ci.variant_id, ci.quantity, p.id AS product_id, p.name AS product_name, p.slug, v.sku,
            concat_ws(' / ', c.model, v.ram_gb || ' GB RAM', v.ssd_gb || ' GB SSD', g.model, v.color) AS configuration,
            v.warranty_months, coalesce(v.sale_price, v.list_price) AS unit_price,
            coalesce(i.available_qty, 0) AS available_qty, (p.active AND v.active) AS active,
            coalesce((SELECT pi.url FROM product_images pi WHERE pi.product_id = p.id ORDER BY pi.position, pi.id LIMIT 1),
                '/images/products/laptop-silver.svg') AS cover_image
        FROM cart_items ci
        JOIN product_variants v ON v.id = ci.variant_id JOIN products p ON p.id = v.product_id
        JOIN cpus c ON c.id = v.cpu_id JOIN gpus g ON g.id = v.gpu_id
        LEFT JOIN sku_inventory i ON i.variant_id = v.id
        WHERE ci.user_id = ? ORDER BY ci.id
        """;
    private static final RowMapper<StoredLine> STORED = (rs, row) -> new StoredLine(
        rs.getLong("id"), rs.getLong("variant_id"), rs.getInt("quantity"));
    private static final RowMapper<CartLineResponse> ROW = (rs, row) -> {
        long price = rs.getLong("unit_price"); int quantity = rs.getInt("quantity");
        Long safePrice = price <= MAX_SAFE_MONEY ? price : null;
        Long total = price <= MAX_SAFE_MONEY / quantity ? price * quantity : null;
        return new CartLineResponse(rs.getLong("id"), rs.getLong("variant_id"), rs.getLong("product_id"),
            rs.getString("product_name"), rs.getString("slug"), rs.getString("sku"), rs.getString("configuration"),
            rs.getInt("warranty_months"), quantity, safePrice, total, rs.getLong("available_qty"),
            rs.getBoolean("active"), rs.getString("cover_image"));
    };
    public CartRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    public List<CartLineResponse> list(Long userId) { return jdbc.query(READ, ROW, userId); }
    public List<StoredLine> selected(Long userId, List<Long> ids) {
        var args = new java.util.ArrayList<Object>(); args.add(userId); args.addAll(ids);
        String placeholders = String.join(",", java.util.Collections.nCopies(ids.size(), "?"));
        return jdbc.query("SELECT id, variant_id, quantity FROM cart_items WHERE user_id = ? AND id IN (" + placeholders + ") ORDER BY id", STORED, args.toArray());
    }
    public void deleteSelected(Long userId, List<Long> ids) {
        for (Long id : ids) delete(userId, id);
    }
    public Optional<StoredLine> owned(Long userId, Long id) {
        return jdbc.query("SELECT id, variant_id, quantity FROM cart_items WHERE user_id = ? AND id = ?", STORED, userId, id)
            .stream().findFirst();
    }
    public Optional<StoredLine> byVariant(Long userId, Long variantId) {
        return jdbc.query("SELECT id, variant_id, quantity FROM cart_items WHERE user_id = ? AND variant_id = ?", STORED, userId, variantId)
            .stream().findFirst();
    }
    public Long insert(Long userId, Long variantId, int quantity) {
        return jdbc.queryForObject("INSERT INTO cart_items(user_id, variant_id, quantity) VALUES (?, ?, ?) RETURNING id",
            Long.class, userId, variantId, quantity);
    }
    public void update(Long userId, Long id, int quantity) {
        jdbc.update("UPDATE cart_items SET quantity = ? WHERE id = ? AND user_id = ?", quantity, id, userId);
    }
    public void delete(Long userId, Long id) {
        jdbc.update("DELETE FROM cart_items WHERE id = ? AND user_id = ?", id, userId);
    }
}
