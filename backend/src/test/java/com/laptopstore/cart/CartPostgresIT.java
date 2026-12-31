package com.laptopstore.cart;

import com.fasterxml.jackson.databind.JsonNode;
import com.laptopstore.auth.SessionHttpTestSupport;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class CartPostgresIT extends SessionHttpTestSupport {
    private static final String CART = "/api/v1/cart";
    private MockHttpServletResponse a, b, admin;
    private long buyerId, productId, variantId;

    @BeforeEach
    void fixture() throws Exception {
        a = signIn(true); b = registerOtherUser(); admin = registerOtherUser();
        buyerId = body(a).at("/user/id").asLong();
        db.update("UPDATE users SET role = 'ADMIN' WHERE id = ?", body(admin).at("/user/id").asLong());
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        productId = db.queryForObject("""
            INSERT INTO products(brand_id, name, slug)
            SELECT id, 'Laptop giỏ thử', ? FROM brands ORDER BY id LIMIT 1 RETURNING id
            """, Long.class, "cart-" + suffix);
        variantId = db.queryForObject("""
            INSERT INTO product_variants(product_id, sku, cpu_id, ram_gb, ssd_gb, gpu_id, color, list_price, warranty_months)
            SELECT ?, ?, cpu_id, 16, 512, gpu_id, 'Silver', 20000000, 24
            FROM product_variants ORDER BY id LIMIT 1 RETURNING id
            """, Long.class, productId, "CART_" + suffix.toUpperCase());
        db.update("""
            INSERT INTO stock_movements(variant_id, kind, delta, reason, actor_id)
            VALUES (?, 'ADJUSTMENT', 10, 'Fixture giỏ', ?)
            """, variantId, buyerId);
    }

    private MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, MockHttpServletResponse actor) throws Exception {
        var csrf = actor.getCookie(CSRF);
        return request.secure(true).cookie(csrf).header(HEADER, csrf.getValue())
            .header("Authorization", "Bearer " + access(actor)).contentType("application/json");
    }
    private ResultActions add(MockHttpServletResponse actor, long variant, int quantity) throws Exception {
        return mvc.perform(as(post(CART + "/items"), actor)
            .content(json.writeValueAsBytes(Map.of("variantId", variant, "quantity", quantity))));
    }
    private JsonNode list(MockHttpServletResponse actor) throws Exception {
        return body(mvc.perform(as(get(CART), actor)).andExpect(status().isOk()).andReturn().getResponse());
    }

    @Test
    void addsMergesSetsQuantityReloadsAndDeletesWithoutHoldingStock() throws Exception {
        assertThat(list(a).size()).isZero();
        var first = body(add(a, variantId, 1).andExpect(status().isCreated()).andReturn().getResponse());
        long id = first.path("id").asLong();
        add(a, variantId, 2).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id))
            .andExpect(jsonPath("$.quantity").value(3)).andExpect(jsonPath("$.lineTotal").value(60000000));
        mvc.perform(as(patch(CART + "/items/" + id), a).content("{\"quantity\":2}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.quantity").value(2));
        assertThat(list(a).get(0).path("quantity").asInt()).isEqualTo(2);
        assertThat(db.queryForObject("SELECT quantity FROM cart_items WHERE id = ?", Integer.class, id)).isEqualTo(2);
        assertThat(db.queryForObject("SELECT available_qty FROM sku_inventory WHERE variant_id = ?", Long.class, variantId)).isEqualTo(10);
        assertThat(db.queryForObject("SELECT count(*) FROM stock_movements WHERE variant_id = ?", Long.class, variantId)).isEqualTo(1);
        mvc.perform(as(delete(CART + "/items/" + id), a)).andExpect(status().isNoContent());
        mvc.perform(as(delete(CART + "/items/" + id), a)).andExpect(status().isNoContent());
        assertThat(list(a).size()).isZero();
    }

    @Test
    void isolatesOwnersAndDoesNotExposeInternalInventoryOrBuyerId() throws Exception {
        long id = body(add(a, variantId, 1).andExpect(status().isCreated()).andReturn().getResponse()).path("id").asLong();
        assertThat(list(b).size()).isZero();
        mvc.perform(as(patch(CART + "/items/" + id), b).content("{\"quantity\":2}"))
            .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("CART_ITEM_NOT_FOUND"));
        mvc.perform(as(delete(CART + "/items/" + id), b)).andExpect(status().isNoContent());
        mvc.perform(as(get(CART).param("userId", String.valueOf(buyerId)), b))
            .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        JsonNode line = list(a).get(0);
        assertThat(line.path("quantity").asInt()).isEqualTo(1);
        assertThat(line.has("userId")).isFalse(); assertThat(line.has("onHand")).isFalse();
        assertThat(line.has("temporaryQty")).isFalse(); assertThat(line.has("confirmedQty")).isFalse();
        add(b, variantId, 10).andExpect(status().isCreated());
        assertThat(list(a).get(0).path("availableQty").asLong()).isEqualTo(10);
    }

    @Test
    void reflectsCurrentPriceStockAndInactiveStateWithoutDiscardingCart() throws Exception {
        long id = body(add(a, variantId, 3).andExpect(status().isCreated()).andReturn().getResponse()).path("id").asLong();
        db.update("UPDATE product_variants SET sale_price = 17000000 WHERE id = ?", variantId);
        assertThat(list(a).get(0).path("lineTotal").asLong()).isEqualTo(51000000);
        db.update("INSERT INTO stock_movements(variant_id, kind, delta, reason, actor_id) VALUES (?, 'ADJUSTMENT', -9, 'Giảm tồn', ?)", variantId, buyerId);
        assertThat(list(a).get(0).path("availableQty").asLong()).isEqualTo(1);
        mvc.perform(as(patch(CART + "/items/" + id), a).content("{\"quantity\":2}"))
            .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CART_STOCK_UNAVAILABLE"));
        mvc.perform(as(patch(CART + "/items/" + id), a).content("{\"quantity\":1}"))
            .andExpect(status().isOk());
        db.update("UPDATE products SET active = false WHERE id = ?", productId);
        assertThat(list(a).get(0).path("active").asBoolean()).isFalse();
        add(a, variantId, 1).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CART_VARIANT_UNAVAILABLE"));
        mvc.perform(as(delete(CART + "/items/" + id), a)).andExpect(status().isNoContent());
    }

    @Test
    void concurrentAddsKeepOneLineAndEveryQuantity() throws Exception {
        var gate = new CountDownLatch(1);
        try (var workers = Executors.newFixedThreadPool(2)) {
            var first = workers.submit(() -> { gate.await(5, TimeUnit.SECONDS); return add(a, variantId, 2).andReturn().getResponse().getStatus(); });
            var second = workers.submit(() -> { gate.await(5, TimeUnit.SECONDS); return add(a, variantId, 3).andReturn().getResponse().getStatus(); });
            gate.countDown();
            assertThat(List.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS))).containsExactlyInAnyOrder(201, 200);
        }
        JsonNode lines = list(a);
        assertThat(lines.size()).isEqualTo(1); assertThat(lines.get(0).path("quantity").asInt()).isEqualTo(5);
    }

    @Test
    void rejectsBadNumbersUnknownFieldsMissingSkuAndInsufficientStock() throws Exception {
        for (String quantity : List.of("0", "-1", "1.5", "null", "2147483648", "\"1\"")) {
            mvc.perform(as(post(CART + "/items"), a).content("{\"variantId\":" + variantId + ",\"quantity\":" + quantity + "}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
        for (String variant : List.of("0", "1.5", "null", "\"1\"")) {
            mvc.perform(as(post(CART + "/items"), a).content("{\"variantId\":" + variant + ",\"quantity\":1}"))
                .andExpect(status().isBadRequest());
        }
        mvc.perform(as(post(CART + "/items"), a).content("{\"variantId\":" + variantId + ",\"quantity\":1,\"userId\":1}"))
            .andExpect(status().isBadRequest());
        add(a, Long.MAX_VALUE, 1).andExpect(status().isBadRequest());
        add(a, variantId, 11).andExpect(status().isConflict()).andExpect(jsonPath("$.fieldErrors.quantity").isNotEmpty());
        assertThat(list(a).size()).isZero();
        long id = body(add(a, variantId, 1).andExpect(status().isCreated()).andReturn().getResponse()).path("id").asLong();
        mvc.perform(as(patch(CART + "/items/" + id), a).content("{\"quantity\":0}"))
            .andExpect(status().isBadRequest());
        assertThat(list(a).size()).isEqualTo(1);
    }

    @Test
    void refusesMoneyOutsideSafeJsonRangeAndRollsBackTheWrite() throws Exception {
        db.update("UPDATE product_variants SET list_price = 9007199254740991 WHERE id = ?", variantId);
        add(a, variantId, 2).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CART_TOTAL_TOO_LARGE"));
        assertThat(db.queryForObject("SELECT count(*) FROM cart_items WHERE user_id = ?", Long.class, buyerId)).isZero();
    }

    @Test
    void repricedCartRemainsReadableReducibleAndDeletable() throws Exception {
        db.update("UPDATE product_variants SET list_price = 4503599627370495 WHERE id = ?", variantId);
        long id = body(add(a, variantId, 2).andExpect(status().isCreated()).andReturn().getResponse()).path("id").asLong();
        db.update("UPDATE product_variants SET list_price = 4503599627370496 WHERE id = ?", variantId);
        JsonNode row = list(a).get(0);
        assertThat(row.path("id").asLong()).isEqualTo(id);
        assertThat(row.path("lineTotal").isNull()).isTrue();
        assertThat(row.path("unitPrice").asLong()).isEqualTo(4503599627370496L);
        mvc.perform(as(patch(CART + "/items/" + id), a).content("{\"quantity\":1}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.lineTotal").value(4503599627370496L));
        db.update("UPDATE product_variants SET list_price = 9223372036854775807 WHERE id = ?", variantId);
        assertThat(list(a).get(0).path("unitPrice").isNull()).isTrue();
        mvc.perform(as(delete(CART + "/items/" + id), a)).andExpect(status().isNoContent());
        assertThat(list(a).size()).isZero();
    }

    @Test
    void aggregateOverflowAfterRepricingDoesNotHideOtherwiseSafeLines() throws Exception {
        long another = db.queryForObject("""
            INSERT INTO product_variants(product_id, sku, cpu_id, ram_gb, ssd_gb, gpu_id, color, list_price, warranty_months)
            SELECT product_id, sku || '_B', cpu_id, ram_gb, ssd_gb, gpu_id, 'Black', 3000000000000000, warranty_months
            FROM product_variants WHERE id = ? RETURNING id
            """, Long.class, variantId);
        db.update("INSERT INTO stock_movements(variant_id, kind, delta, reason, actor_id) VALUES (?, 'ADJUSTMENT', 10, 'Fixture giỏ', ?)", another, buyerId);
        db.update("UPDATE product_variants SET list_price = 3000000000000000 WHERE id = ?", variantId);
        long id = body(add(a, variantId, 1).andExpect(status().isCreated()).andReturn().getResponse()).path("id").asLong();
        add(a, another, 1).andExpect(status().isCreated());
        db.update("UPDATE product_variants SET list_price = 4503599627370496 WHERE id IN (?, ?)", variantId, another);
        assertThat(list(a).size()).isEqualTo(2);
        mvc.perform(as(delete(CART + "/items/" + id), a)).andExpect(status().isNoContent());
        assertThat(list(a).size()).isEqualTo(1);
    }

    @Test
    void enforcesCustomerAndCsrfForAllWrites() throws Exception {
        mvc.perform(get(CART)).andExpect(status().isUnauthorized());
        for (var request : List.of(get(CART), post(CART + "/items"), patch(CART + "/items/1"), delete(CART + "/items/1"))) {
            mvc.perform(as(request, admin).content("{}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        }
        mvc.perform(post(CART + "/items").header("Authorization", "Bearer " + access(a))
            .contentType("application/json").content("{}"))
            .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("CSRF_INVALID"));
    }
}
