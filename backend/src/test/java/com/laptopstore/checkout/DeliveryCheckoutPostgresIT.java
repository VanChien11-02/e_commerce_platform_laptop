package com.laptopstore.checkout;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.laptopstore.auth.SessionHttpTestSupport;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@TestPropertySource(properties="app.delivery.provider=FIXTURE")
class DeliveryCheckoutPostgresIT extends SessionHttpTestSupport {
    private static final String ROOT="/api/v1/checkout";
    private MockHttpServletResponse a,b,admin;
    private long buyer,variant,line;
    @BeforeEach void fixture() throws Exception {
        a=signIn(true); b=registerOtherUser(); admin=registerOtherUser(); buyer=body(a).at("/user/id").asLong();
        long adminId=body(admin).at("/user/id").asLong();db.update("UPDATE users SET role='ADMIN' WHERE id=?",adminId);
        String tag=UUID.randomUUID().toString().replace("-","").substring(0,12);
        long product=db.queryForObject("INSERT INTO products(brand_id,name,slug) SELECT id,'Delivery laptop',? FROM brands ORDER BY id LIMIT 1 RETURNING id",Long.class,"delivery-"+tag);
        variant=db.queryForObject("""
            INSERT INTO product_variants(product_id,sku,cpu_id,ram_gb,ssd_gb,gpu_id,color,list_price,warranty_months)
            SELECT ?,?,cpu_id,16,512,gpu_id,'Silver',20000000,24 FROM product_variants ORDER BY id LIMIT 1 RETURNING id
            """,Long.class,product,"DL_"+tag.toUpperCase());
        db.update("INSERT INTO stock_movements(variant_id,kind,delta,reason,actor_id) VALUES (?,'ADJUSTMENT',5,'Delivery fixture',?)",variant,adminId);
        line=db.queryForObject("INSERT INTO cart_items(user_id,variant_id,quantity) VALUES (?,?,1) RETURNING id",Long.class,buyer,variant);
    }
    private MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request,MockHttpServletResponse actor) throws Exception {
        var csrf=actor.getCookie(CSRF);return request.secure(true).cookie(csrf).header(HEADER,csrf.getValue()).header("Authorization","Bearer "+access(actor)).contentType("application/json");
    }
    private String address(String code) throws Exception {
        var settings=body(mvc.perform(as(get(ROOT+"/delivery-settings"),a)).andExpect(status().isOk()).andReturn().getResponse());
        if(code.equals("PICKUP"))return settings.path("originAddress").asText();
        for(var item:settings.path("destinations"))if(item.path("code").asText().equals(code))return item.path("address").asText();
        throw new AssertionError("Missing fixture "+code);
    }
    private ResultActions options(String destination) throws Exception {
        return mvc.perform(as(post(ROOT+"/delivery-options"),a).content(json.writeValueAsBytes(Map.of("shippingAddress",destination))));
    }
    private JsonNode preview(String method,String destination) throws Exception {
        return body(mvc.perform(as(post(ROOT+"/preview"),a).content(json.writeValueAsBytes(Map.of("cartItemIds",List.of(line),"deliveryMethod",method,"shippingAddress",destination))))
            .andExpect(status().isOk()).andReturn().getResponse());
    }
    private ObjectNode input(String method,String destination) throws Exception {
        var quote=preview(method,destination);var value=json.createObjectNode();value.put("requestKey",UUID.randomUUID().toString());value.put("quoteId",quote.path("quoteId").asText());
        value.putArray("cartItemIds").add(line);value.put("recipientName","Khách delivery");value.put("recipientPhone","0901234567");value.put("shippingAddress",destination);value.put("deliveryMethod",method);value.put("paymentMethod","COD");
        var expected=value.putObject("expectedQuote");for(String field:List.of("discountAmount","shippingFee","totalDue"))expected.set(field,quote.get(field));
        var rows=expected.putArray("items");for(var item:quote.path("items")){var row=rows.addObject();for(String field:List.of("cartItemId","variantId","quantity","unitPrice"))row.set(field,item.get(field));}
        return value;
    }
    private ResultActions place(MockHttpServletResponse actor,ObjectNode input) throws Exception {
        return mvc.perform(as(post(ROOT+"/orders"),actor).content(json.writeValueAsBytes(input)));
    }
    private void unchanged(){assertThat(db.queryForObject("SELECT count(*) FROM orders WHERE user_id=?",Long.class,buyer)).isZero();assertThat(db.queryForObject("SELECT quantity FROM cart_items WHERE id=?",Integer.class,line)).isEqualTo(1);}

    @Test void settingsAndServerTariffsExposeFixturesAndRounding() throws Exception {
        options(address("OVER_5KM")).andExpect(status().isOk()).andExpect(jsonPath("$.options[1].fee").value(23000));
        options(address("MEDIUM")).andExpect(status().isOk()).andExpect(jsonPath("$.options[1].fee").value(44000)).andExpect(jsonPath("$.options[2].fee").value(85000));
        options(address("OVER_20KM")).andExpect(status().isOk()).andExpect(jsonPath("$.options[2].available").value(false)).andExpect(jsonPath("$.options[2].fee").isEmpty());
        options(address("OUTSIDE")).andExpect(status().isOk()).andExpect(jsonPath("$.options[1].available").value(false)); unchanged();
    }
    @Test void providerFailuresDoNotBecomeFreeHomeDelivery() throws Exception {
        for(String code:List.of("AMBIGUOUS","NO_ROUTE","TIMEOUT","QUOTA")) {
            options(address(code)).andExpect(status().isOk()).andExpect(jsonPath("$.options[0].available").value(true))
                .andExpect(jsonPath("$.options[1].available").value(false)).andExpect(jsonPath("$.options[1].fee").isEmpty());
            mvc.perform(as(post(ROOT+"/preview"),a).content(json.writeValueAsBytes(Map.of("cartItemIds",List.of(line),"deliveryMethod","STANDARD","shippingAddress",address(code)))))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DELIVERY_UNAVAILABLE"));
        } unchanged();
    }
    @Test void quoteHasDbExpiryAndAuthoritativeFee() throws Exception {
        var quote=preview("STANDARD",address("OVER_5KM"));
        assertThat(UUID.fromString(quote.path("quoteId").asText())).isNotNull();
        assertThat(java.time.Duration.between(java.time.Instant.parse(quote.path("serverNow").asText()),java.time.Instant.parse(quote.path("expiresAt").asText())).toSeconds()).isEqualTo(300);
        assertThat(quote.path("shippingFee").asLong()).isEqualTo(23000);assertThat(quote.path("totalDue").asLong()).isEqualTo(20023000);
        assertThat(quote.at("/delivery/provider").asText()).isEqualTo("FIXTURE");unchanged();
    }
    @Test void orderPersistsDeliverySnapshotAndReloadKeepsIt() throws Exception {
        String destination=address("MEDIUM");var input=input("EXPRESS",destination);
        var created=body(place(a,input).andExpect(status().isOk()).andExpect(jsonPath("$.shippingFee").value(85000)).andExpect(jsonPath("$.totalDue").value(20085000)).andReturn().getResponse());
        assertThat(created.at("/delivery/method").asText()).isEqualTo("EXPRESS");assertThat(created.at("/delivery/distanceMeters").asLong()).isEqualTo(12200);
        db.update("UPDATE product_variants SET list_price=21000000 WHERE id=?",variant);
        var reloaded=body(mvc.perform(as(get("/api/v1/orders/"+created.path("id").asLong()),a)).andExpect(status().isOk()).andReturn().getResponse());
        assertThat(reloaded.get("delivery")).isEqualTo(created.get("delivery"));assertThat(reloaded.path("shippingAddress").asText()).isEqualTo(destination);
        assertThat(db.queryForObject("SELECT count(*) FROM cart_items WHERE id=?",Long.class,line)).isZero();
    }
    @Test void contextAndFeeTamperingCannotChangeServerQuote() throws Exception {
        var original=input("STANDARD",address("NEAR"));
        for(String field:List.of("deliveryMethod","shippingAddress")) {
            var forged=original.deepCopy();forged.put(field,field.equals("deliveryMethod")?"EXPRESS":address("MEDIUM"));
            place(a,forged).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CHECKOUT_QUOTE_CHANGED"));unchanged();
        }
        var forged=original.deepCopy();((ObjectNode)forged.get("expectedQuote")).put("shippingFee",0);
        place(a,forged).andExpect(status().isConflict());unchanged();
        forged=original.deepCopy();forged.put("shippingFee",0);place(a,forged).andExpect(status().isBadRequest());unchanged();
    }
    @Test void quoteOwnershipAndRequiredFieldsAreEnforced() throws Exception {
        var input=input("STANDARD",address("NEAR"));
        place(b,input).andExpect(status().isNotFound());unchanged();
        for(String field:List.of("quoteId","deliveryMethod")){var missing=input.deepCopy();missing.remove(field);place(a,missing).andExpect(status().isBadRequest());}
        var missing=input.deepCopy();((ObjectNode)missing.get("expectedQuote")).remove("shippingFee");place(a,missing).andExpect(status().isBadRequest());unchanged();
    }
    @Test void expiryRejectsButReplayOfCommittedOrderStillWorks() throws Exception {
        var input=input("STANDARD",address("NEAR"));UUID id=UUID.fromString(input.path("quoteId").asText());
        db.update("UPDATE checkout_quotes SET expires_at=created_at+interval '1 microsecond' WHERE id=?",id);
        place(a,input).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CHECKOUT_QUOTE_EXPIRED"));unchanged();
        input=input("STANDARD",address("NEAR"));var order=body(place(a,input).andExpect(status().isOk()).andReturn().getResponse());
        db.update("UPDATE checkout_quotes SET expires_at=created_at+interval '1 microsecond' WHERE id=?",UUID.fromString(input.path("quoteId").asText()));
        place(a,input).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(order.path("id").asLong()));
    }
    @Test void consumedQuoteCannotCreateAnotherOrderWithNewKey() throws Exception {
        var input=input("PICKUP",address("PICKUP"));place(a,input).andExpect(status().isOk());input.put("requestKey",UUID.randomUUID().toString());
        place(a,input).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CHECKOUT_QUOTE_USED"));
        assertThat(db.queryForObject("SELECT count(*) FROM orders WHERE user_id=?",Long.class,buyer)).isEqualTo(1);
    }
    @Test void cleanupRetainsConsumedQuoteAndReplayRecoveryAfterExpiryAndPolicyChange() throws Exception {
        var input=input("PICKUP",address("PICKUP"));var order=body(place(a,input).andExpect(status().isOk()).andReturn().getResponse());
        var id=UUID.fromString(input.path("quoteId").asText());
        db.update("UPDATE checkout_quotes SET created_at=clock_timestamp()-interval '4 days',expires_at=clock_timestamp()-interval '2 days',payload=jsonb_set(payload,'{delivery,policyVersion}','\"old-policy\"'::jsonb) WHERE id=?",id);
        mvc.perform(as(post("/api/v1/admin/checkout/quotes/cleanup"),admin).content("{\"dryRun\":false}")).andExpect(status().isOk());
        assertThat(db.queryForObject("SELECT count(*) FROM checkout_quotes WHERE id=? AND order_id=?",Long.class,id,order.path("id").asLong())).isEqualTo(1);
        place(a,input).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(order.path("id").asLong()));
        mvc.perform(as(get(ROOT+"/orders/by-request-key/"+input.path("requestKey").asText()),a)).andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(order.path("id").asLong()));
        assertThat(db.queryForObject("SELECT count(*) FROM orders WHERE user_id=?",Long.class,buyer)).isEqualTo(1);
        assertThat(db.queryForObject("SELECT on_hand FROM sku_inventory WHERE variant_id=?",Long.class,variant)).isEqualTo(5);
        assertThat(db.queryForObject("SELECT available_qty FROM sku_inventory WHERE variant_id=?",Long.class,variant)).isEqualTo(5);
    }
    @Test void cleanupOfUnusedQuoteDoesNotTouchCartStockOrCreateAnOrder() throws Exception {
        var input=input("PICKUP",address("PICKUP"));var id=UUID.fromString(input.path("quoteId").asText());
        db.update("UPDATE checkout_quotes SET created_at=clock_timestamp()-interval '4 days',expires_at=clock_timestamp()-interval '2 days' WHERE id=?",id);
        mvc.perform(as(post("/api/v1/admin/checkout/quotes/cleanup"),admin).content("{\"dryRun\":false}")).andExpect(status().isOk());
        place(a,input).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("CHECKOUT_QUOTE_NOT_FOUND"));
        unchanged();assertThat(db.queryForObject("SELECT on_hand FROM sku_inventory WHERE variant_id=?",Long.class,variant)).isEqualTo(5);
    }
    @Test void changedPolicyRequiresNewQuote() throws Exception {
        var input=input("STANDARD",address("NEAR"));
        db.update("UPDATE checkout_quotes SET payload=jsonb_set(payload,'{delivery,policyVersion}','\"old-policy\"'::jsonb) WHERE id=?",UUID.fromString(input.path("quoteId").asText()));
        place(a,input).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DELIVERY_POLICY_CHANGED"));unchanged();
    }
    @Test void expiryIsCheckedAfterWaitingForStockLock() throws Exception {
        var input=input("STANDARD",address("NEAR"));
        try(var connection=db.getDataSource().getConnection();var workers=Executors.newSingleThreadExecutor()) {
            connection.setAutoCommit(false);try(var lock=connection.prepareStatement("SELECT id FROM product_variants WHERE id=? FOR UPDATE")){lock.setLong(1,variant);lock.executeQuery();}
            db.update("UPDATE checkout_quotes SET expires_at=clock_timestamp()+interval '2 seconds' WHERE id=?",UUID.fromString(input.path("quoteId").asText()));
            var result=workers.submit(()->place(a,input).andReturn().getResponse());
            long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(1);boolean blocked=false;
            while(System.nanoTime()<deadline&&!blocked){blocked=db.queryForObject("SELECT EXISTS(SELECT 1 FROM pg_stat_activity WHERE datname=current_database() AND wait_event_type='Lock' AND query ILIKE '%product_variants%')",Boolean.class);if(!blocked)Thread.sleep(20);}
            assertThat(blocked).as("checkout must wait on SKU before TTL passes").isTrue();Thread.sleep(2100);connection.commit();
            var response=result.get(10,TimeUnit.SECONDS);assertThat(response.getStatus()).isEqualTo(409);assertThat(body(response).path("code").asText()).isEqualTo("CHECKOUT_QUOTE_EXPIRED");
        }unchanged();
    }
    @Test void pickupHandoffIsAdminOnlyAtomicAndStartsWarranty() throws Exception {
        var input=input("PICKUP",address("PICKUP"));var order=body(place(a,input).andExpect(status().isOk()).andReturn().getResponse());long id=order.path("id").asLong();
        mvc.perform(as(post("/api/v1/admin/orders/"+id+"/pickup"),a)).andExpect(status().isForbidden());
        mvc.perform(as(post("/api/v1/admin/orders/"+id+"/confirm"),admin)).andExpect(status().isOk());
        mvc.perform(as(post("/api/v1/admin/orders/"+id+"/ship"),admin)).andExpect(status().isConflict());
        mvc.perform(as(post("/api/v1/admin/orders/"+id+"/pickup"),admin)).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DELIVERED"))
            .andExpect(jsonPath("$.paymentStatus").value("PAID")).andExpect(jsonPath("$.items[0].warrantyStartsOn").isNotEmpty());
        mvc.perform(as(post("/api/v1/admin/orders/"+id+"/pickup"),admin)).andExpect(status().isConflict());
        assertThat(db.queryForObject("SELECT count(*) FROM stock_movements WHERE order_id=? AND kind='EXPORT'",Long.class,id)).isEqualTo(1);
        assertThat(db.queryForObject("SELECT on_hand FROM sku_inventory WHERE variant_id=?",Long.class,variant)).isEqualTo(4);
    }
    @Test void courierOrderCannotUsePickupEndpoint() throws Exception {
        var input=input("STANDARD",address("NEAR"));long id=body(place(a,input).andExpect(status().isOk()).andReturn().getResponse()).path("id").asLong();
        mvc.perform(as(post("/api/v1/admin/orders/"+id+"/confirm"),admin)).andExpect(status().isOk());
        mvc.perform(as(post("/api/v1/admin/orders/"+id+"/pickup"),admin)).andExpect(status().isConflict());
        mvc.perform(as(post("/api/v1/admin/orders/"+id+"/ship"),admin)).andExpect(status().isOk());
    }
}
