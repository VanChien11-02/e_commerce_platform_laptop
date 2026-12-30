package com.laptopstore.catalog.repository;

import com.laptopstore.catalog.dto.CatalogFilter;
import com.laptopstore.catalog.dto.CatalogProductMatchResponse;
import com.laptopstore.catalog.dto.SkuInventoryRow;
import com.laptopstore.catalog.dto.VariantSnapshot;
import com.laptopstore.catalog.entity.GpuType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Repository
public class CatalogReadRepository {
    private final JdbcTemplate jdbcTemplate;

    public CatalogReadRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<CatalogProductMatchResponse> findMatchingProducts(CatalogFilter filter) {
        List<String> where = new ArrayList<>();
        List<Object> params = new ArrayList<>();

        where.add("p.active = true");
        where.add("v.active = true");

        if (!filter.includeOutOfStock()) {
            where.add("coalesce(s.available_qty, 0) > 0");
        }
        if (filter.brandId() != null) {
            where.add("p.brand_id = ?");
            params.add(filter.brandId());
        }
        if (filter.categoryId() != null) {
            where.add("""
                EXISTS (
                    SELECT 1 FROM product_categories pc
                    WHERE pc.product_id = p.id AND pc.category_id = ?
                )
                """);
            params.add(filter.categoryId());
        }
        if (filter.cpuId() != null) {
            where.add("v.cpu_id = ?");
            params.add(filter.cpuId());
        }
        if (filter.gpuId() != null) {
            where.add("v.gpu_id = ?");
            params.add(filter.gpuId());
        }
        if (filter.gpuType() != null) {
            where.add("g.type = ?");
            params.add(filter.gpuType().name());
        }
        if (filter.ramGb() != null) {
            where.add("v.ram_gb = ?");
            params.add(filter.ramGb());
        }
        if (filter.ssdGb() != null) {
            where.add("v.ssd_gb = ?");
            params.add(filter.ssdGb());
        }
        if (filter.minPrice() != null) {
            where.add("coalesce(v.sale_price, v.list_price) >= ?");
            params.add(filter.minPrice());
        }
        if (filter.maxPrice() != null) {
            where.add("coalesce(v.sale_price, v.list_price) < ?");
            params.add(filter.maxPrice());
        }
        if (filter.q() != null && !filter.q().isBlank()) {
            String keyword = filter.q().trim();
            where.add("""
                (
                    strpos(lower(p.name), lower(?)) > 0
                    OR strpos(lower(b.name), lower(?)) > 0
                    OR strpos(lower(v.sku), lower(?)) > 0
                    OR strpos(lower(c.model), lower(?)) > 0
                    OR strpos(lower(g.model), lower(?)) > 0
                )
                """);
            for (int i = 0; i < 5; i++) {
                params.add(keyword);
            }
        }

        String outerOrder = "price_desc".equals(filter.sort())
            ? "display_price DESC, product_id ASC"
            : "display_price ASC, product_id ASC";

        String sql = """
            WITH matched AS (
                SELECT DISTINCT ON (p.id)
                       p.id AS product_id,
                       p.slug,
                       p.name,
                       p.brand_id,
                       b.name AS brand_name,
                       p.screen,
                       p.weight_grams,
                       (
                           SELECT pi.url
                           FROM product_images pi
                           WHERE pi.product_id = p.id
                           ORDER BY pi.position ASC
                           LIMIT 1
                       ) AS cover_image_url,
                       coalesce(
                           (
                               SELECT array_agg(pc2.category_id ORDER BY pc2.category_id)
                               FROM product_categories pc2
                               WHERE pc2.product_id = p.id
                           ),
                           ARRAY[]::bigint[]
                       ) AS category_ids,
                       v.id AS selected_variant_id,
                       v.sku AS selected_sku,
                       c.model AS cpu_model,
                       v.ram_gb,
                       v.ssd_gb,
                       g.model AS gpu_model,
                       g.type AS gpu_type,
                       v.color,
                       v.list_price,
                       v.sale_price,
                       coalesce(v.sale_price, v.list_price) AS display_price,
                       v.warranty_months,
                       coalesce(s.available_qty, 0) AS available_qty,
                       count(*) OVER (PARTITION BY p.id) AS matching_variant_count
                FROM products p
                JOIN brands b ON b.id = p.brand_id
                JOIN product_variants v ON v.product_id = p.id
                JOIN cpus c ON c.id = v.cpu_id
                JOIN gpus g ON g.id = v.gpu_id
                LEFT JOIN sku_inventory s ON s.variant_id = v.id
                WHERE %s
                ORDER BY p.id, coalesce(v.sale_price, v.list_price) ASC, v.id ASC
            )
            SELECT *
            FROM matched
            ORDER BY %s
            """.formatted(String.join(" AND ", where), outerOrder);

        return jdbcTemplate.query(sql, (rs, rowNum) -> mapCatalogMatch(rs), params.toArray());
    }

    public Map<Long, SkuInventoryRow> getInventoryByVariantIds(Collection<Long> variantIds) {
        if (variantIds == null || variantIds.isEmpty()) {
            return Map.of();
        }
        String placeholders = String.join(",", Collections.nCopies(variantIds.size(), "?"));
        String sql = """
            SELECT variant_id, sku, on_hand, temporary_qty, confirmed_qty, available_qty
            FROM sku_inventory
            WHERE variant_id IN (%s)
            """.formatted(placeholders);

        Map<Long, SkuInventoryRow> result = new LinkedHashMap<>();
        jdbcTemplate.query(sql, rs -> {
            SkuInventoryRow row = new SkuInventoryRow(
                rs.getLong("variant_id"),
                rs.getString("sku"),
                rs.getLong("on_hand"),
                rs.getLong("temporary_qty"),
                rs.getLong("confirmed_qty"),
                rs.getLong("available_qty")
            );
            result.put(row.variantId(), row);
        }, variantIds.toArray());
        return result;
    }

    public Optional<VariantSnapshot> findVariantSnapshotById(Long variantId) {
        String sql = """
            SELECT v.id AS variant_id,
                   p.id AS product_id,
                   v.sku,
                   p.name AS product_name,
                   c.brand AS cpu_brand,
                   c.series AS cpu_series,
                   c.model AS cpu_model,
                   v.ram_gb,
                   v.ssd_gb,
                   g.model AS gpu_model,
                   v.color,
                   v.list_price,
                   v.sale_price,
                   coalesce(v.sale_price, v.list_price) AS effective_price,
                   v.warranty_months,
                   p.active AS product_active,
                   v.active AS variant_active
            FROM product_variants v
            JOIN products p ON p.id = v.product_id
            JOIN cpus c ON c.id = v.cpu_id
            JOIN gpus g ON g.id = v.gpu_id
            WHERE v.id = ?
            """;

        List<VariantSnapshot> rows = jdbcTemplate.query(sql, (rs, rowNum) -> {
            Long salePrice = rs.getObject("sale_price", Long.class);
            String config = formatConfig(
                rs.getString("cpu_brand"),
                rs.getString("cpu_series"),
                rs.getString("cpu_model"),
                rs.getInt("ram_gb"),
                rs.getInt("ssd_gb"),
                rs.getString("gpu_model"),
                rs.getString("color")
            );
            return new VariantSnapshot(
                rs.getLong("variant_id"),
                rs.getLong("product_id"),
                rs.getString("sku"),
                rs.getString("product_name"),
                config,
                rs.getLong("list_price"),
                salePrice,
                rs.getLong("effective_price"),
                rs.getInt("warranty_months"),
                rs.getBoolean("product_active"),
                rs.getBoolean("variant_active")
            );
        }, variantId);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    public boolean lockVariantForUpdate(Long variantId) {
        List<Long> ids = jdbcTemplate.query(
            "SELECT id FROM product_variants WHERE id = ? FOR UPDATE",
            (rs, rowNum) -> rs.getLong("id"),
            variantId
        );
        return !ids.isEmpty();
    }

    public boolean hasVariantHistory(Long variantId) {
        Boolean exists = jdbcTemplate.queryForObject(
            """
            SELECT EXISTS (SELECT 1 FROM stock_movements WHERE variant_id = ?)
                OR EXISTS (SELECT 1 FROM order_items WHERE variant_id = ?)
            """,
            Boolean.class,
            variantId,
            variantId
        );
        return Boolean.TRUE.equals(exists);
    }

    private CatalogProductMatchResponse mapCatalogMatch(ResultSet rs) throws SQLException {
        Long salePrice = rs.getObject("sale_price", Long.class);
        Integer weightGrams = rs.getObject("weight_grams", Integer.class);
        List<Long> categoryIds = readLongArray(rs.getArray("category_ids"));
        return new CatalogProductMatchResponse(
            rs.getLong("product_id"),
            rs.getString("slug"),
            rs.getString("name"),
            rs.getLong("brand_id"),
            rs.getString("brand_name"),
            rs.getString("screen"),
            weightGrams,
            rs.getString("cover_image_url"),
            categoryIds,
            rs.getLong("selected_variant_id"),
            rs.getString("selected_sku"),
            rs.getString("cpu_model"),
            rs.getInt("ram_gb"),
            rs.getInt("ssd_gb"),
            rs.getString("gpu_model"),
            GpuType.valueOf(rs.getString("gpu_type")),
            rs.getString("color"),
            rs.getLong("list_price"),
            salePrice,
            rs.getLong("display_price"),
            rs.getInt("warranty_months"),
            rs.getLong("available_qty"),
            rs.getInt("matching_variant_count")
        );
    }

    private List<Long> readLongArray(Array array) throws SQLException {
        if (array == null) {
            return List.of();
        }
        Long[] values = (Long[]) array.getArray();
        return values == null ? List.of() : List.of(values);
    }

    public static String formatConfig(String cpuBrand, String cpuSeries, String cpuModel, int ramGb, int ssdGb, String gpuModel, String color) {
        String ssdText = ssdGb >= 1024 && ssdGb % 1024 == 0 ? (ssdGb / 1024) + " TB SSD" : ssdGb + " GB SSD";
        return cpuBrand + " " + cpuSeries + " " + cpuModel
            + " · " + ramGb + " GB RAM"
            + " · " + ssdText
            + " · " + gpuModel
            + " · " + color;
    }
}
