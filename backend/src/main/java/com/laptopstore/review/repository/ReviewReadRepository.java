package com.laptopstore.review.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class ReviewReadRepository {

    private static final String BASE_SELECT = """
        SELECT r.id,
               r.order_item_id,
               i.order_id,
               v.product_id,
               o.user_id,
               u.full_name AS user_name,
               i.sku,
               i.configuration,
               r.rating,
               r.body,
               r.visible,
               r.created_at
        FROM reviews r
        JOIN order_items i ON i.id = r.order_item_id
        JOIN product_variants v ON v.id = i.variant_id
        JOIN orders o ON o.id = i.order_id
        JOIN users u ON u.id = o.user_id
        """;

    private static final RowMapper<ReviewDetailRow> REVIEW_ROW_MAPPER = (rs, rowNum) -> new ReviewDetailRow(
        rs.getLong("id"),
        rs.getLong("order_item_id"),
        rs.getLong("order_id"),
        rs.getLong("product_id"),
        rs.getLong("user_id"),
        rs.getString("user_name"),
        rs.getString("sku"),
        rs.getString("configuration"),
        rs.getInt("rating"),
        rs.getString("body"),
        rs.getBoolean("visible"),
        readInstant(rs, "created_at")
    );

    private final JdbcTemplate jdbcTemplate;

    public ReviewReadRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<ReviewDetailRow> findVisibleByProductId(Long productId) {
        return jdbcTemplate.query(
            BASE_SELECT + " WHERE v.product_id = ? AND r.visible = true ORDER BY r.created_at DESC, r.id DESC",
            REVIEW_ROW_MAPPER,
            productId
        );
    }

    public List<ReviewDetailRow> findByOrderId(Long orderId) {
        return jdbcTemplate.query(
            BASE_SELECT + " WHERE i.order_id = ? ORDER BY r.created_at DESC, r.id DESC",
            REVIEW_ROW_MAPPER,
            orderId
        );
    }

    public List<ReviewDetailRow> findAdminReviews(Long productId, Boolean visible) {
        StringBuilder sql = new StringBuilder(BASE_SELECT).append(" WHERE 1 = 1");
        List<Object> params = new ArrayList<>();
        if (productId != null) {
            sql.append(" AND v.product_id = ?");
            params.add(productId);
        }
        if (visible != null) {
            sql.append(" AND r.visible = ?");
            params.add(visible);
        }
        sql.append(" ORDER BY r.created_at DESC, r.id DESC");
        return jdbcTemplate.query(sql.toString(), REVIEW_ROW_MAPPER, params.toArray());
    }

    public Optional<ReviewDetailRow> findByIdDetailed(Long reviewId) {
        List<ReviewDetailRow> rows = jdbcTemplate.query(
            BASE_SELECT + " WHERE r.id = ?",
            REVIEW_ROW_MAPPER,
            reviewId
        );
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    private static Instant readInstant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }

    public record ReviewDetailRow(
        long id,
        long orderItemId,
        long orderId,
        long productId,
        long userId,
        String userName,
        String sku,
        String configuration,
        int rating,
        String body,
        boolean visible,
        Instant createdAt
    ) {
    }
}
