package com.laptopstore.ai.service;

import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Parameterized read-only database search over real laptop catalog & inventory tables.
 * Never executes dynamic or AI-generated SQL and always caps candidate rows returned.
 */
@Service
public class ProductSearchService {
    private static final int MAX_CANDIDATES = 18;

    private final JdbcTemplate jdbcTemplate;

    public ProductSearchService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public record CatalogVariantCandidate(
        Long productId,
        Long variantId,
        String slug,
        String sku,
        String productName,
        String brandName,
        List<String> categories,
        String cpuBrand,
        String cpuSeries,
        String cpuModel,
        String gpuBrand,
        String gpuModel,
        String gpuType,
        int ramGb,
        int ssdGb,
        String screen,
        Integer weightGrams,
        String color,
        int warrantyMonths,
        long listPrice,
        Long salePrice,
        long effectivePrice,
        long availableQty,
        boolean productActive,
        boolean variantActive,
        String description,
        String imageUrl
    ) {
        public String cpuLabel() {
            return (cpuBrand + " " + cpuSeries + " " + cpuModel).replaceAll("\\s+", " ").trim();
        }

        public String gpuLabel() {
            if (gpuModel != null && gpuBrand != null && gpuModel.toLowerCase(Locale.ROOT).startsWith(gpuBrand.toLowerCase(Locale.ROOT))) {
                return gpuModel;
            }
            return (gpuBrand + " " + gpuModel).replaceAll("\\s+", " ").trim();
        }

        public boolean isActive() {
            return productActive && variantActive;
        }

        public boolean isInStock() {
            return isActive() && availableQty > 0;
        }

        public String productUrl() {
            return "/products/" + slug + "?sku=" + sku + "&variantId=" + variantId;
        }
    }

    public record SearchCriteria(
        Long minBudget,
        Long maxBudget,
        String brand,
        Integer minRamGb,
        Integer minSsdGb,
        Boolean dedicatedGpu,
        Integer maxWeightGrams,
        List<String> keywords,
        boolean includeOutOfStock,
        int limit
    ) {
        public int effectiveLimit() {
            if (limit <= 0) {
                return MAX_CANDIDATES;
            }
            return Math.min(limit, MAX_CANDIDATES);
        }
    }

    private static final String BASE_SELECT = """
        SELECT p.id AS product_id,
               v.id AS variant_id,
               p.slug,
               v.sku,
               p.name AS product_name,
               b.name AS brand_name,
               coalesce(
                   (
                       SELECT array_agg(cat.name ORDER BY cat.name)
                       FROM product_categories pc
                       JOIN categories cat ON cat.id = pc.category_id
                       WHERE pc.product_id = p.id
                   ),
                   ARRAY[]::text[]
               ) AS category_names,
               c.brand AS cpu_brand,
               c.series AS cpu_series,
               c.model AS cpu_model,
               g.brand AS gpu_brand,
               g.model AS gpu_model,
               g.type AS gpu_type,
               v.ram_gb,
               v.ssd_gb,
               p.screen,
               p.weight_grams,
               v.color,
               v.warranty_months,
               v.list_price,
               v.sale_price,
               coalesce(v.sale_price, v.list_price) AS effective_price,
               coalesce(s.available_qty, 0) AS available_qty,
               p.active AS product_active,
               v.active AS variant_active,
               p.description,
               (
                   SELECT pi.url
                   FROM product_images pi
                   WHERE pi.product_id = p.id
                   ORDER BY pi.position ASC
                   LIMIT 1
               ) AS image_url
        FROM product_variants v
        JOIN products p ON p.id = v.product_id
        JOIN brands b ON b.id = p.brand_id
        JOIN cpus c ON c.id = v.cpu_id
        JOIN gpus g ON g.id = v.gpu_id
        LEFT JOIN sku_inventory s ON s.variant_id = v.id
        """;

    public List<CatalogVariantCandidate> searchCandidates(SearchCriteria criteria) {
        List<String> where = new ArrayList<>();
        List<Object> params = new ArrayList<>();

        where.add("p.active = true");
        where.add("v.active = true");

        if (!criteria.includeOutOfStock()) {
            where.add("coalesce(s.available_qty, 0) > 0");
        }
        if (criteria.brand() != null && !criteria.brand().isBlank()) {
            where.add("lower(b.name) = lower(?)");
            params.add(criteria.brand().trim());
        }
        if (criteria.minBudget() != null && criteria.minBudget() > 0) {
            where.add("coalesce(v.sale_price, v.list_price) >= ?");
            params.add(criteria.minBudget());
        }
        if (criteria.maxBudget() != null && criteria.maxBudget() > 0) {
            where.add("coalesce(v.sale_price, v.list_price) <= ?");
            params.add(criteria.maxBudget());
        }
        if (criteria.minRamGb() != null && criteria.minRamGb() > 0) {
            where.add("v.ram_gb >= ?");
            params.add(criteria.minRamGb());
        }
        if (criteria.minSsdGb() != null && criteria.minSsdGb() > 0) {
            where.add("v.ssd_gb >= ?");
            params.add(criteria.minSsdGb());
        }
        if (Boolean.TRUE.equals(criteria.dedicatedGpu())) {
            where.add("g.type = 'DEDICATED'");
        }
        if (criteria.maxWeightGrams() != null && criteria.maxWeightGrams() > 0) {
            where.add("p.weight_grams IS NOT NULL AND p.weight_grams <= ?");
            params.add(criteria.maxWeightGrams());
        }
        if (criteria.keywords() != null && !criteria.keywords().isEmpty()) {
            List<String> kwClauses = new ArrayList<>();
            for (String raw : criteria.keywords()) {
                if (raw == null || raw.isBlank()) {
                    continue;
                }
                String kw = raw.trim();
                kwClauses.add("""
                    (
                        strpos(lower(p.name), lower(?)) > 0
                        OR strpos(lower(p.slug), lower(?)) > 0
                        OR strpos(lower(b.name), lower(?)) > 0
                        OR strpos(lower(v.sku), lower(?)) > 0
                        OR strpos(lower(c.series), lower(?)) > 0
                        OR strpos(lower(c.model), lower(?)) > 0
                        OR strpos(lower(g.model), lower(?)) > 0
                        OR strpos(lower(p.description), lower(?)) > 0
                    )
                    """);
                for (int i = 0; i < 8; i++) {
                    params.add(kw);
                }
            }
            if (!kwClauses.isEmpty()) {
                where.add("(" + String.join(" OR ", kwClauses) + ")");
            }
        }

        params.add(criteria.effectiveLimit());

        String sql = BASE_SELECT
            + " WHERE " + String.join(" AND ", where)
            + " ORDER BY (CASE WHEN coalesce(s.available_qty, 0) > 0 THEN 0 ELSE 1 END) ASC,"
            + " coalesce(v.sale_price, v.list_price) ASC, v.id ASC LIMIT ?";

        return jdbcTemplate.query(sql, (rs, rowNum) -> mapRow(rs), params.toArray());
    }

    public List<CatalogVariantCandidate> findByProductIds(Collection<Long> productIds) {
        if (productIds == null || productIds.isEmpty()) {
            return List.of();
        }
        List<Long> uniqueIds = new ArrayList<>(new LinkedHashSet<>(productIds));
        String placeholders = String.join(",", Collections.nCopies(uniqueIds.size(), "?"));
        String sql = BASE_SELECT
            + " WHERE p.id IN (" + placeholders + ")"
            + " ORDER BY p.id ASC, (CASE WHEN p.active AND v.active AND coalesce(s.available_qty, 0) > 0 THEN 0 ELSE 1 END) ASC,"
            + " coalesce(v.sale_price, v.list_price) ASC, v.id ASC";
        return jdbcTemplate.query(sql, (rs, rowNum) -> mapRow(rs), uniqueIds.toArray());
    }

    public List<CatalogVariantCandidate> findByVariantIds(Collection<Long> variantIds) {
        if (variantIds == null || variantIds.isEmpty()) {
            return List.of();
        }
        List<Long> uniqueIds = new ArrayList<>(new LinkedHashSet<>(variantIds));
        String placeholders = String.join(",", Collections.nCopies(uniqueIds.size(), "?"));
        String sql = BASE_SELECT
            + " WHERE v.id IN (" + placeholders + ")"
            + " ORDER BY v.id ASC";
        return jdbcTemplate.query(sql, (rs, rowNum) -> mapRow(rs), uniqueIds.toArray());
    }

    public List<CatalogVariantCandidate> findBySkus(Collection<String> skus) {
        if (skus == null || skus.isEmpty()) {
            return List.of();
        }
        List<String> normalized = skus.stream()
            .filter(s -> s != null && !s.isBlank())
            .map(s -> s.trim().toUpperCase(Locale.ROOT))
            .distinct()
            .toList();
        if (normalized.isEmpty()) {
            return List.of();
        }
        String placeholders = String.join(",", Collections.nCopies(normalized.size(), "?"));
        String sql = BASE_SELECT
            + " WHERE upper(v.sku) IN (" + placeholders + ")"
            + " ORDER BY v.id ASC";
        return jdbcTemplate.query(sql, (rs, rowNum) -> mapRow(rs), normalized.toArray());
    }

    public List<CatalogVariantCandidate> findMentionedInText(String text, int maxResults) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        String lower = text.toLowerCase(Locale.ROOT);
        // Load bounded active variants to match explicit product names / SKUs mentioned in customer text
        String sql = BASE_SELECT
            + " WHERE p.active = true AND v.active = true"
            + " ORDER BY (CASE WHEN coalesce(s.available_qty, 0) > 0 THEN 0 ELSE 1 END) ASC,"
            + " coalesce(v.sale_price, v.list_price) ASC, v.id ASC LIMIT 60";
        List<CatalogVariantCandidate> catalog = jdbcTemplate.query(sql, (rs, rowNum) -> mapRow(rs));

        Map<Long, CatalogVariantCandidate> matchedByProduct = new LinkedHashMap<>();
        List<CatalogVariantCandidate> exactSkuMatches = new ArrayList<>();
        Set<Long> exactSkuVariantIds = new LinkedHashSet<>();

        for (CatalogVariantCandidate c : catalog) {
            String skuLower = c.sku().toLowerCase(Locale.ROOT);
            if (lower.contains(skuLower)) {
                exactSkuMatches.add(c);
                exactSkuVariantIds.add(c.variantId());
            }
        }
        if (exactSkuMatches.size() >= 2) {
            return exactSkuMatches.stream().limit(maxResults).toList();
        }

        for (CatalogVariantCandidate c : exactSkuMatches) {
            matchedByProduct.putIfAbsent(c.productId(), c);
        }

        for (CatalogVariantCandidate c : catalog) {
            if (exactSkuVariantIds.contains(c.variantId())) {
                continue;
            }
            String nameLower = c.productName().toLowerCase(Locale.ROOT);
            String slugToken = c.slug().toLowerCase(Locale.ROOT).replace('-', ' ');
            // Also check model tokens like "a15", "b14", "c16", "a14", "b15", "c14"
            String shortModel = extractShortModelCode(c.productName());
            boolean matched = lower.contains(nameLower)
                || lower.contains(slugToken)
                || (shortModel != null && containsWholeWord(lower, shortModel));
            if (matched) {
                matchedByProduct.putIfAbsent(c.productId(), c);
            }
        }

        return matchedByProduct.values().stream().limit(maxResults).toList();
    }

    public List<CatalogVariantCandidate> findActiveCatalogSample(int limit) {
        int safeLimit = Math.max(1, Math.min(limit, MAX_CANDIDATES));
        String sql = BASE_SELECT
            + " WHERE p.active = true AND v.active = true"
            + " ORDER BY (CASE WHEN coalesce(s.available_qty, 0) > 0 THEN 0 ELSE 1 END) ASC,"
            + " coalesce(v.sale_price, v.list_price) ASC, v.id ASC LIMIT ?";
        return jdbcTemplate.query(sql, (rs, rowNum) -> mapRow(rs), safeLimit);
    }

    private static String extractShortModelCode(String productName) {
        if (productName == null) {
            return null;
        }
        for (String token : productName.split("\\s+")) {
            String clean = token.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
            if (clean.length() >= 3 && clean.matches("^[a-z]{1,2}[0-9]{2,3}[a-z0-9]*$")) {
                return clean;
            }
        }
        return null;
    }

    private static boolean containsWholeWord(String haystack, String token) {
        int idx = haystack.indexOf(token);
        while (idx >= 0) {
            boolean leftOk = idx == 0 || !Character.isLetterOrDigit(haystack.charAt(idx - 1));
            int end = idx + token.length();
            boolean rightOk = end >= haystack.length() || !Character.isLetterOrDigit(haystack.charAt(end));
            if (leftOk && rightOk) {
                return true;
            }
            idx = haystack.indexOf(token, idx + 1);
        }
        return false;
    }

    private CatalogVariantCandidate mapRow(ResultSet rs) throws SQLException {
        return new CatalogVariantCandidate(
            rs.getLong("product_id"),
            rs.getLong("variant_id"),
            rs.getString("slug"),
            rs.getString("sku"),
            rs.getString("product_name"),
            rs.getString("brand_name"),
            readStringArray(rs.getArray("category_names")),
            rs.getString("cpu_brand"),
            rs.getString("cpu_series"),
            rs.getString("cpu_model"),
            rs.getString("gpu_brand"),
            rs.getString("gpu_model"),
            rs.getString("gpu_type"),
            rs.getInt("ram_gb"),
            rs.getInt("ssd_gb"),
            rs.getString("screen"),
            rs.getObject("weight_grams", Integer.class),
            rs.getString("color"),
            rs.getInt("warranty_months"),
            rs.getLong("list_price"),
            rs.getObject("sale_price", Long.class),
            rs.getLong("effective_price"),
            rs.getLong("available_qty"),
            rs.getBoolean("product_active"),
            rs.getBoolean("variant_active"),
            rs.getString("description"),
            rs.getString("image_url")
        );
    }

    private List<String> readStringArray(Array array) throws SQLException {
        if (array == null) {
            return List.of();
        }
        Object raw = array.getArray();
        if (raw instanceof String[] strings) {
            return List.of(strings);
        }
        return List.of();
    }
}
