package com.laptopstore.checkout;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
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

class CheckoutPostgresIT extends SessionHttpTestSupport {
    private static final String ROOT = "/api/v1/checkout";
    private static final String ORIGIN = "227 Nguyễn Văn Cừ, TP.HCM";
    private MockHttpServletResponse a, b, admin;
    private long buyer, variant, otherVariant, line, otherLine;
    private String code;

    @BeforeEach void fixture() throws Exception {
        a = signIn(true); b = registerOtherUser(); admin = registerOtherUser();
        buyer = body(a).at("/user/id").asLong();
        db.update("UPDATE users SET role = 'ADMIN' WHERE id = ?", body(admin).at("/user/id").asLong());
        String tag = UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
        long product = db.queryForObject("INSERT INTO products(brand_id,name,slug) SELECT id,'Laptop checkout',? FROM brands ORDER BY id LIMIT 1 RETURNING id", Long.class, "checkout-" + tag.toLowerCase());
        variant = db.queryForObject("""
            INSERT INTO product_variants(product_id,sku,cpu_id,ram_gb,ssd_gb,gpu_id,color,list_price,warranty_months)
            SELECT ?,?,cpu_id,16,512,gpu_id,'Silver',20000000,24 FROM product_variants ORDER BY id LIMIT 1 RETURNING id
            """, Long.class, product, "CK_" + tag);
        otherVariant = db.queryForObject("""
            INSERT INTO product_variants(product_id,sku,cpu_id,ram_gb,ssd_gb,gpu_id,color,list_price,warranty_months)
            SELECT product_id,sku || '_B',cpu_id,ram_gb,ssd_gb,gpu_id,'Black',18000000,24 FROM product_variants WHERE id = ? RETURNING id
            """, Long.class, variant);
        for (long id : List.of(variant, otherVariant))
            db.update("INSERT INTO stock_movements(variant_id,kind,delta,reason,actor_id) VALUES (?,'ADJUSTMENT',10,'Checkout fixture',?)", id, buyer);
        line = cartLine(buyer, variant, 2); otherLine = cartLine(buyer, otherVariant, 1);
        code = "CHECK" + tag;
        db.update("""
            INSERT INTO vouchers(code,discount_type,discount_value,min_subtotal,usage_limit,usage_limit_per_user,starts_at,ends_at)
            VALUES (?,'FIXED',1000000,10000000,10,2,clock_timestamp()-interval '1 day',clock_timestamp()+interval '1 day')
            """, code);
    }
    private long cartLine(long user, long sku, int quantity) {
        return db.queryForObject("INSERT INTO cart_items(user_id,variant_id,quantity) VALUES (?,?,?) RETURNING id", Long.class, user, sku, quantity);
    }
    private MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, MockHttpServletResponse actor) throws Exception {
        var csrf = actor.getCookie(CSRF);
        return request.secure(true).cookie(csrf).header(HEADER, csrf.getValue()).header("Authorization", "Bearer " + access(actor)).contentType("application/json");
    }
    private ResultActions preview(MockHttpServletResponse actor, long id, String voucher) throws Exception {
        return mvc.perform(as(post(ROOT + "/preview"), actor).content(json.writeValueAsBytes(Map.of("cartItemIds", List.of(id), "voucherCode", voucher,"deliveryMethod","PICKUP","shippingAddress",ORIGIN))));
    }
    private ObjectNode request(MockHttpServletResponse actor, long id, String voucher) throws Exception {
        JsonNode quote = body(preview(actor, id, voucher).andExpect(status().isOk()).andReturn().getResponse());
        var input = json.createObjectNode();
        input.put("requestKey", UUID.randomUUID().toString()); input.putArray("cartItemIds").add(id);
        input.put("quoteId",quote.path("quoteId").asText());input.put("deliveryMethod","PICKUP");
        input.put("recipientName", "  Nguyễn An  "); input.put("recipientPhone", "0901234567");
        input.put("shippingAddress", "  "+ORIGIN+"  "); input.put("paymentMethod", "COD"); input.put("voucherCode", voucher);
        var expected = input.putObject("expectedQuote"); expected.put("discountAmount", quote.path("discountAmount").asLong()); expected.put("totalDue", quote.path("totalDue").asLong());
        expected.put("shippingFee",quote.path("shippingFee").asLong());
        var items = expected.putArray("items");
        for (var item : quote.path("items")) {
            var row = items.addObject();
            for (String field : List.of("cartItemId", "variantId", "quantity", "unitPrice")) row.set(field, item.get(field));
        }
        return input;
    }
    private ResultActions place(MockHttpServletResponse actor, ObjectNode input) throws Exception {
        return mvc.perform(as(post(ROOT + "/orders"), actor).content(json.writeValueAsBytes(input)));
    }
    private long orderCount() { return db.queryForObject("SELECT count(*) FROM orders WHERE user_id = ?", Long.class, buyer); }
    private void cartUnchanged() { assertThat(db.queryForObject("SELECT count(*) FROM cart_items WHERE user_id = ?", Long.class, buyer)).isEqualTo(2); assertThat(orderCount()).isZero(); }

    @Test void previewUsesCurrentPricesAndSqlVoucherWithoutConsumingAnything() throws Exception {
        preview(a, line, "  " + code.toLowerCase() + " ").andExpect(status().isOk())
            .andExpect(jsonPath("$.subtotal").value(40000000)).andExpect(jsonPath("$.discountAmount").value(1000000))
            .andExpect(jsonPath("$.totalDue").value(39000000)).andExpect(jsonPath("$.shippingFee").value(0))
            .andExpect(jsonPath("$.voucherCode").value(code)).andExpect(jsonPath("$.availablePaymentMethods[0]").value("COD"));
        cartUnchanged();
        assertThat(db.queryForObject("SELECT available_qty FROM sku_inventory WHERE variant_id = ?", Long.class, variant)).isEqualTo(10);
    }
    @Test void codStoresSnapshotsAndDeletesOnlySelectedRowsInOneTransaction() throws Exception {
        var input = request(a, line, code);
        var order = body(place(a, input).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING"))
            .andExpect(jsonPath("$.paymentStatus").value("UNPAID")).andReturn().getResponse());
        assertThat(order.path("recipientName").asText()).isEqualTo("Nguyễn An");
        assertThat(order.path("shippingAddress").asText()).isEqualTo(ORIGIN);
        assertThat(order.path("items").get(0).path("unitPrice").asLong()).isEqualTo(20000000);
        assertThat(order.path("items").get(0).path("warrantyMonths").asInt()).isEqualTo(24);
        assertThat(order.path("history").size()).isEqualTo(1);
        assertThat(order.path("holdUntil").isNull()).isTrue();
        assertThat(db.queryForList("SELECT id FROM cart_items WHERE user_id = ?", Long.class, buyer)).containsExactly(otherLine);
        assertThat(db.queryForObject("SELECT available_qty FROM sku_inventory WHERE variant_id = ?", Long.class, variant)).isEqualTo(10);
        assertThat(db.queryForObject("SELECT count(*) FROM stock_movements WHERE variant_id = ?", Long.class, variant)).isEqualTo(1);
        db.update("UPDATE product_variants SET list_price = 23000000 WHERE id = ?", variant);
        mvc.perform(as(get("/api/v1/orders/" + order.path("id").asLong()), a)).andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].unitPrice").value(20000000)).andExpect(jsonPath("$.totalDue").value(39000000));
        assertThat(db.queryForObject("SELECT address FROM users WHERE id = ?", String.class, buyer)).isNull();
    }
    @Test void stalePriceAndQuantityRequireNewConsentAndRollback() throws Exception {
        var input = request(a, line, "");
        db.update("UPDATE product_variants SET list_price = 21000000 WHERE id = ?", variant);
        place(a, input).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CHECKOUT_QUOTE_CHANGED")); cartUnchanged();
        input = request(a, line, ""); db.update("UPDATE cart_items SET quantity = 1 WHERE id = ?", line);
        place(a, input).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CHECKOUT_QUOTE_CHANGED")); cartUnchanged();
        place(a, request(a, line, "")).andExpect(status().isOk()).andExpect(jsonPath("$.subtotal").value(21000000));
    }
    @Test void replayIsConcurrentSafeAndRecoverableAfterCartDeletionVoucherExhaustion() throws Exception {
        db.update("UPDATE vouchers SET usage_limit = 1 WHERE code = ?", code);
        var input = request(a, line, code); var gate = new CountDownLatch(1);
        JsonNode first, second;
        try (var workers = Executors.newFixedThreadPool(2)) {
            var one = workers.submit(() -> { gate.await(5, TimeUnit.SECONDS); return body(place(a, input).andExpect(status().isOk()).andReturn().getResponse()); });
            var two = workers.submit(() -> { gate.await(5, TimeUnit.SECONDS); return body(place(a, input).andExpect(status().isOk()).andReturn().getResponse()); });
            gate.countDown(); first = one.get(15, TimeUnit.SECONDS); second = two.get(15, TimeUnit.SECONDS);
        }
        assertThat(second.path("id")).isEqualTo(first.path("id")); assertThat(orderCount()).isEqualTo(1);
        String recovery = ROOT + "/orders/by-request-key/" + input.path("requestKey").asText();
        mvc.perform(as(get(recovery), a)).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(first.path("id").asLong()));
        mvc.perform(as(get(recovery), b)).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("CHECKOUT_ATTEMPT_NOT_FOUND"));
        input.put("recipientName", "Người khác");
        place(a, input).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CHECKOUT_REQUEST_KEY_REUSED"));
    }
    @Test void concurrentBuyersCannotOveruseLastVoucher() throws Exception {
        db.update("UPDATE vouchers SET usage_limit = 1 WHERE code = ?", code);
        long bLine = cartLine(body(b).at("/user/id").asLong(), variant, 1);
        var aInput = request(a, line, code); var bInput = request(b, bLine, code); var gate = new CountDownLatch(1);
        try (var workers = Executors.newFixedThreadPool(2)) {
            var one = workers.submit(() -> { gate.await(); return place(a, aInput).andReturn().getResponse(); });
            var two = workers.submit(() -> { gate.await(); return place(b, bInput).andReturn().getResponse(); }); gate.countDown();
            var responses = List.of(one.get(15, TimeUnit.SECONDS), two.get(15, TimeUnit.SECONDS));
            assertThat(responses.stream().map(MockHttpServletResponse::getStatus).toList()).containsExactlyInAnyOrder(200,409);
            var loser = responses.stream().filter(r -> r.getStatus() == 409).findFirst().orElseThrow();
            assertThat(body(loser).path("code").asText()).isEqualTo("VOUCHER_LIMIT_REACHED");
        }
        assertThat(db.queryForObject("SELECT count(*) FROM orders WHERE voucher_code = ?", Long.class, code)).isEqualTo(1);
        assertThat(db.queryForObject("SELECT count(*) FROM cart_items WHERE id IN (?,?)", Long.class, line, bLine)).isEqualTo(1);
    }
    @Test void voucherChangesExpiryAndQuotaNeverConsumeCart() throws Exception {
        var input = request(a, line, code);
        db.update("UPDATE vouchers SET discount_value = 2000000 WHERE code = ?", code);
        place(a, input).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CHECKOUT_QUOTE_CHANGED")); cartUnchanged();
        input = request(a, line, code);
        db.update("UPDATE vouchers SET ends_at = clock_timestamp()-interval '1 hour' WHERE code = ?", code);
        place(a, input).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("VOUCHER_NOT_APPLICABLE")); cartUnchanged();
        preview(a, line, "UNKNOWN").andExpect(status().isConflict()).andExpect(jsonPath("$.fieldErrors.voucherCode").isNotEmpty());
    }
    @Test void percentVoucherUsesSqlCapAndMinimum() throws Exception {
        db.update("UPDATE vouchers SET discount_type = 'PERCENTAGE',discount_value = 10,max_discount = 2000000 WHERE code = ?", code);
        preview(a,line,code).andExpect(status().isOk()).andExpect(jsonPath("$.discountAmount").value(2000000));
        db.update("UPDATE vouchers SET min_subtotal = 50000000 WHERE code = ?",code);
        preview(a,line,code).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("VOUCHER_NOT_APPLICABLE")); cartUnchanged();
    }
    @Test void ownershipRoleCsrfAndPayloadAreEnforced() throws Exception {
        preview(b,line,"").andExpect(status().isNotFound()); preview(admin,line,"").andExpect(status().isForbidden());
        mvc.perform(post(ROOT+"/preview").secure(true).header("Authorization","Bearer "+access(a)).contentType("application/json").content("{\"cartItemIds\":["+line+"]}"))
            .andExpect(status().isForbidden());
        var input = request(a,line,""); input.put("userId",buyer);
        place(a,input).andExpect(status().isBadRequest()); input.remove("userId");
        input.put("subtotal",1); place(a,input).andExpect(status().isBadRequest()); input.remove("subtotal");
        input.put("paymentMethod","QR"); place(a,input).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CHECKOUT_PAYMENT_UNAVAILABLE")); cartUnchanged();
        for (String ids : List.of("[]", "["+line+","+line+"]", "[1.5]", "[\"1\"]", "[null]")) {
            mvc.perform(as(post(ROOT+"/preview"),a).content("{\"cartItemIds\":"+ids+"}")).andExpect(status().isBadRequest());
        }
        input = request(a,line,""); ((ObjectNode) input.at("/expectedQuote/items/0")).put("unitPrice",1);
        place(a,input).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CHECKOUT_QUOTE_CHANGED")); cartUnchanged();
    }
    @Test void currentStockInactiveAndUnsafeMoneyRollbackEverything() throws Exception {
        var input = request(a,line,code);
        db.update("INSERT INTO stock_movements(variant_id,kind,delta,reason,actor_id) VALUES (?,'ADJUSTMENT',-9,'Fixture shortage',?)",variant,buyer);
        place(a,input).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("STOCK_UNAVAILABLE")); cartUnchanged();
        db.update("UPDATE product_variants SET active=false WHERE id=?",variant);
        preview(a,line,code).andExpect(status().isConflict()); cartUnchanged();
        db.update("UPDATE product_variants SET active=true,list_price=9223372036854775807 WHERE id=?",otherVariant);
        preview(a,otherLine,"").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CART_TOTAL_TOO_LARGE")); cartUnchanged();
    }
    @Test void multipleSelectedLinesArePricedTogetherAndExpectedSelectionMustMatch() throws Exception {
        var input = request(a,line,code); input.withArray("cartItemIds").add(otherLine);
        place(a,input).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("CHECKOUT_INVALID_SELECTION")); cartUnchanged();
        var preview = body(mvc.perform(as(post(ROOT+"/preview"),a).content(json.writeValueAsBytes(Map.of("cartItemIds",List.of(line,otherLine),"voucherCode",code,"deliveryMethod","PICKUP","shippingAddress",ORIGIN))))
            .andExpect(status().isOk()).andExpect(jsonPath("$.subtotal").value(58000000)).andReturn().getResponse());
        var expected = (ObjectNode) input.get("expectedQuote"); expected.put("totalDue",57000000);
        input.put("quoteId",preview.path("quoteId").asText());
        var rows = expected.putArray("items");
        for (var item : preview.path("items")) {
            var row = rows.addObject(); for (String name : List.of("cartItemId","variantId","quantity","unitPrice")) row.set(name,item.get(name));
        }
        place(a,input).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(2)).andExpect(jsonPath("$.totalDue").value(57000000));
        assertThat(db.queryForObject("SELECT count(*) FROM cart_items WHERE user_id=?",Long.class,buyer)).isZero();
    }
    @Test void perBuyerVoucherQuotaAppliesOnlyAfterSuccessfulOrder() throws Exception {
        db.update("UPDATE vouchers SET usage_limit_per_user=1 WHERE code=?",code);
        var input = request(a,line,code); place(a,input).andExpect(status().isOk());
        preview(a,otherLine,code).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("VOUCHER_LIMIT_REACHED"));
        long bLine=cartLine(body(b).at("/user/id").asLong(),variant,1);
        preview(b,bLine,code).andExpect(status().isOk());
    }
    @Test void accountClosureAndCheckoutSerializeOnBuyer() throws Exception {
        var input=request(a,line,""); var gate=new CountDownLatch(1);
        try(var workers=Executors.newFixedThreadPool(2)) {
            var order=workers.submit(() -> { gate.await(); return place(a,input).andReturn().getResponse(); });
            var close=workers.submit(() -> { gate.await(); return mvc.perform(as(delete("/api/v1/admin/users/"+buyer),admin)).andReturn().getResponse(); });
            gate.countDown(); int orderStatus=order.get(15,TimeUnit.SECONDS).getStatus(), closeStatus=close.get(15,TimeUnit.SECONDS).getStatus();
            if(closeStatus==204) { assertThat(orderStatus).isIn(401,409); cartUnchanged(); }
            else { assertThat(closeStatus).isEqualTo(409); assertThat(orderStatus).isEqualTo(200); assertThat(orderCount()).isEqualTo(1); }
        }
    }
    @Test void malformedRecipientAndFractionalQuoteNumbersNeverCreateOrders() throws Exception {
        var input=request(a,line,""); input.put("recipientPhone",".........");
        place(a,input).andExpect(status().isBadRequest()); cartUnchanged();
        input.put("recipientPhone","0901234567"); input.put("recipientName","   ");
        place(a,input).andExpect(status().isBadRequest()); cartUnchanged();
        input.put("recipientName","An"); ((ObjectNode)input.at("/expectedQuote/items/0")).put("quantity",1.5);
        place(a,input).andExpect(status().isBadRequest()); cartUnchanged();
    }
}
