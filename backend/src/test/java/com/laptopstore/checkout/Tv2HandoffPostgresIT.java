package com.laptopstore.checkout;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.laptopstore.auth.SessionHttpTestSupport;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import static org.assertj.core.api.Assertions.*;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Characterizes real TV1/2/3/4/5 boundaries; no mocked account/order/refund readers. */
@TestPropertySource(properties={"app.delivery.provider=FIXTURE","springdoc.api-docs.enabled=true"})
class Tv2HandoffPostgresIT extends SessionHttpTestSupport {
    private static final String ROOT="/api/v1/checkout", ORIGIN="227 Nguyễn Văn Cừ, TP.HCM";
    @Autowired PlatformTransactionManager transactions;
    private MockHttpServletResponse a,b,admin;
    private long buyer,a32,a16t,line,otherLine;
    private String code;
    private ObjectNode voucherRequest;
    private long voucherId;
    @BeforeEach void fixture() throws Exception {
        a=signIn(true);b=registerOtherUser();admin=registerOtherUser();buyer=body(a).at("/user/id").asLong();
        db.update("UPDATE users SET role='ADMIN' WHERE id=?",body(admin).at("/user/id").asLong());
        // Keep seed IDs dynamic and restore mutable pricing within this guarded test schema.
        db.update("UPDATE product_variants SET list_price=17900000,sale_price=NULL WHERE sku='A15-32'");
        var catalog=body(mvc.perform(get("/api/v1/products/dell-a15-gen13")).andExpect(status().isOk()).andReturn().getResponse());
        a32=variant(catalog,"A15-32");a16t=variant(catalog,"A15-16T");
        var suppliers=body(mvc.perform(as(get("/api/v1/admin/suppliers"),admin)).andExpect(status().isOk()).andReturn().getResponse());
        var stock=Map.of("supplierId",suppliers.get(0).path("id").asLong(),"referenceCode","HANDOFF_"+UUID.randomUUID().toString().replace("-",""),
            "lines",List.of(Map.of("variantId",a32,"quantity",5,"unitCost",10000000),Map.of("variantId",a16t,"quantity",5,"unitCost",10000000)));
        mvc.perform(as(post("/api/v1/admin/inventory/imports"),admin).content(json.writeValueAsBytes(stock))).andExpect(status().isCreated());
        line=add(a32);otherLine=add(a16t);
        code="TV2_"+UUID.randomUUID().toString().replace("-","").substring(0,12).toUpperCase();
        var voucher=json.createObjectNode();voucher.put("code",code);voucher.put("discountType","FIXED");voucher.put("discountValue",300000);
        voucher.put("minOrderSubtotal",15000000);voucher.put("usageLimit",10);voucher.put("usageLimitPerUser",2);
        voucher.put("startsAt",Instant.now().minusSeconds(86400).toString());voucher.put("endsAt",Instant.now().plusSeconds(86400).toString());voucher.put("active",true);
        voucherRequest=voucher;
        voucherId=body(mvc.perform(as(post("/api/v1/admin/vouchers"),admin).content(json.writeValueAsBytes(voucher))).andExpect(status().isCreated()).andReturn().getResponse()).path("id").asLong();
    }
    private long variant(JsonNode catalog,String sku) {
        for(var value:catalog.path("variants"))if(value.path("sku").asText().equals(sku))return value.path("id").asLong();
        throw new AssertionError("Missing seeded SKU "+sku);
    }
    private MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request,MockHttpServletResponse actor) throws Exception {
        var csrf=actor.getCookie(CSRF);return request.secure(true).cookie(csrf).header(HEADER,csrf.getValue())
            .header("Authorization","Bearer "+access(actor)).contentType("application/json");
    }
    private long add(long variant) throws Exception {
        return body(mvc.perform(as(post("/api/v1/cart/items"),a).content(json.writeValueAsBytes(Map.of("variantId",variant,"quantity",1))))
            .andExpect(status().isCreated()).andReturn().getResponse()).path("id").asLong();
    }
    private JsonNode preview(String method,String address) throws Exception {
        return body(mvc.perform(as(post(ROOT+"/preview"),a).content(json.writeValueAsBytes(Map.of("cartItemIds",List.of(line),"voucherCode",code,"deliveryMethod",method,"shippingAddress",address))))
            .andExpect(status().isOk()).andReturn().getResponse());
    }
    private ObjectNode input(JsonNode quote,String method,String address) {
        var value=json.createObjectNode();value.put("requestKey",UUID.randomUUID().toString());value.put("quoteId",quote.path("quoteId").asText());
        value.putArray("cartItemIds").add(line);value.put("deliveryMethod",method);value.put("shippingAddress",address);
        value.put("recipientName","Khách nghiệm thu TV2");value.put("recipientPhone","0901234567");value.put("paymentMethod","COD");value.put("voucherCode",code);
        var expected=value.putObject("expectedQuote");for(String field:List.of("discountAmount","shippingFee","totalDue"))expected.set(field,quote.get(field));
        var rows=expected.putArray("items");for(var item:quote.path("items")){var row=rows.addObject();for(String field:List.of("cartItemId","variantId","quantity","unitPrice"))row.set(field,item.get(field));}
        return value;
    }
    private ResultActions place(ObjectNode value) throws Exception {return mvc.perform(as(post(ROOT+"/orders"),a).content(json.writeValueAsBytes(value)));}
    private ResultActions closeAccount() throws Exception {return mvc.perform(as(delete("/api/v1/admin/users/"+buyer),admin));}
    private long orderCount(){return db.queryForObject("SELECT count(*) FROM orders WHERE user_id=?",Long.class,buyer);}

    @Test void a32VoucherDeliveryCodReplayAndSnapshotUseActualModuleApis() throws Exception {
        var cart=body(mvc.perform(as(get("/api/v1/cart"),a)).andExpect(status().isOk()).andReturn().getResponse());
        assertThat(cart.findValuesAsText("sku")).containsExactly("A15-32","A15-16T");
        assertThat(cart.get(0).path("configuration").asText()).contains("32 GB RAM","512 GB SSD");
        var settings=body(mvc.perform(as(get(ROOT+"/delivery-settings"),a)).andExpect(status().isOk()).andReturn().getResponse());
        String destination=null;for(var item:settings.path("destinations"))if(item.path("code").asText().equals("OVER_5KM"))destination=item.path("address").asText();
        assertThat(destination).isNotNull();
        var quote=preview("STANDARD",destination);assertThat(quote.path("subtotal").asLong()).isEqualTo(17900000);
        assertThat(quote.path("discountAmount").asLong()).isEqualTo(300000);assertThat(quote.path("shippingFee").asLong()).isEqualTo(23000);
        assertThat(quote.path("totalDue").asLong()).isEqualTo(17623000);
        var value=input(quote,"STANDARD",destination);var order=body(place(value).andExpect(status().isOk()).andReturn().getResponse());
        assertThat(order.at("/items/0/sku").asText()).isEqualTo("A15-32");assertThat(order.at("/items/0/variantId").asLong()).isEqualTo(a32);
        place(value).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(order.path("id").asLong()));
        assertThat(orderCount()).isEqualTo(1);
        mvc.perform(as(get(ROOT+"/orders/by-request-key/"+value.path("requestKey").asText()),a)).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(order.path("id").asLong()));
        var remaining=body(mvc.perform(as(get("/api/v1/cart"),a)).andExpect(status().isOk()).andReturn().getResponse());
        assertThat(remaining.size()).isEqualTo(1);assertThat(remaining.get(0).path("id").asLong()).isEqualTo(otherLine);
        db.update("UPDATE product_variants SET list_price=19900000 WHERE id=?",a32);
        mvc.perform(as(get("/api/v1/orders/"+order.path("id").asLong()),a)).andExpect(status().isOk()).andExpect(jsonPath("$.totalDue").value(17623000))
            .andExpect(jsonPath("$.items[0].unitPrice").value(17900000));
        mvc.perform(as(get(ROOT+"/orders/by-request-key/"+value.path("requestKey").asText()),b)).andExpect(status().isNotFound());
        var evidence=json.createObjectNode();evidence.set("previewRequest",json.valueToTree(Map.of("cartItemIds",List.of(line),"voucherCode",code,"deliveryMethod","STANDARD","shippingAddress",destination)));
        evidence.set("quote",quote);evidence.set("placeRequest",value);evidence.set("order",order);
        Files.writeString(Path.of("target/tv2-handoff-example.json"),json.writerWithDefaultPrettyPrinter().writeValueAsString(evidence));
    }
    @Test void changedPriceRequiresNewQuoteAndFreshConsentBeforeAnyCartDeletion() throws Exception {
        var first=input(preview("PICKUP",ORIGIN),"PICKUP",ORIGIN);
        db.update("UPDATE product_variants SET list_price=18900000 WHERE id=?",a32);
        place(first).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CHECKOUT_QUOTE_CHANGED"));
        assertThat(orderCount()).isZero();assertThat(db.queryForObject("SELECT count(*) FROM cart_items WHERE user_id=?",Long.class,buyer)).isEqualTo(2);
        var next=preview("PICKUP",ORIGIN);assertThat(next.path("totalDue").asLong()).isEqualTo(18600000);
        place(input(next,"PICKUP",ORIGIN)).andExpect(status().isOk()).andExpect(jsonPath("$.totalDue").value(18600000));
    }
    @Test void adminPercentageCapFlowsIntoCheckoutAndUsageCountFromTheCommittedOrder() throws Exception {
        var changed=voucherRequest.deepCopy();changed.put("discountType","PERCENTAGE");changed.put("discountValue",10);changed.put("maxDiscount",500000);
        mvc.perform(as(put("/api/v1/admin/vouchers/"+voucherId),admin).content(json.writeValueAsBytes(changed))).andExpect(status().isOk());
        var quote=preview("PICKUP",ORIGIN);assertThat(quote.path("discountAmount").asLong()).isEqualTo(500000);
        assertThat(quote.path("totalDue").asLong()).isEqualTo(17400000);
        place(input(quote,"PICKUP",ORIGIN)).andExpect(status().isOk()).andExpect(jsonPath("$.discountAmount").value(500000));
        var vouchers=body(mvc.perform(as(get("/api/v1/admin/vouchers"),admin)).andExpect(status().isOk()).andReturn().getResponse());
        JsonNode saved=null;for(var value:vouchers)if(value.path("id").asLong()==voucherId)saved=value;
        assertThat(saved).isNotNull();assertThat(saved.path("usageCount").asLong()).isEqualTo(1);
    }
    @Test void actualCheckoutFirstMakesWaitingDeactivationSeeCommittedPendingOrder() throws Exception {
        var value=input(preview("PICKUP",ORIGIN),"PICKUP",ORIGIN);var tx=new TransactionTemplate(transactions);
        try(var workers=Executors.newSingleThreadExecutor()) {
            Future<MockHttpServletResponse> result=tx.execute(status->{
                try{place(value).andExpect(status().isOk());}catch(Exception failure){throw new AssertionError(failure);}
                var pending=workers.submit(()->closeAccount().andReturn().getResponse());awaitUserWaiter();return pending;
            });
            var response=result.get(10,TimeUnit.SECONDS);assertThat(response.getStatus()).isEqualTo(409);
            assertThat(body(response).path("code").asText()).isEqualTo("USER_HAS_PENDING_ORDERS");
        }
        assertThat(orderCount()).isEqualTo(1);mvc.perform(as(get("/api/v1/users/me"),a)).andExpect(status().isOk());
    }
    @Test void actualDeactivationFirstMakesWaitingCheckoutRereadBuyerAndRollBack() throws Exception {
        var value=input(preview("PICKUP",ORIGIN),"PICKUP",ORIGIN);var tx=new TransactionTemplate(transactions);
        try(var workers=Executors.newSingleThreadExecutor()) {
            Future<MockHttpServletResponse> result=tx.execute(status->{
                try{closeAccount().andExpect(status().isNoContent());}catch(Exception failure){throw new AssertionError(failure);}
                var pending=workers.submit(()->place(value).andReturn().getResponse());awaitUserWaiter();return pending;
            });
            var response=result.get(10,TimeUnit.SECONDS);assertThat(response.getStatus()).isEqualTo(409);
            assertThat(body(response).path("code").asText()).isEqualTo("CART_ACCOUNT_UNAVAILABLE");
        }
        assertThat(orderCount()).isZero();assertThat(db.queryForObject("SELECT count(*) FROM cart_items WHERE user_id=?",Long.class,buyer)).isEqualTo(2);
        assertThat(db.queryForObject("SELECT order_id IS NULL FROM checkout_quotes WHERE id=?",Boolean.class,UUID.fromString(value.path("quoteId").asText()))).isTrue();
        mvc.perform(as(get("/api/v1/users/me"),a)).andExpect(status().isUnauthorized());
    }
    private void awaitUserWaiter() {
        int owner=db.queryForObject("SELECT pg_backend_pid()",Integer.class);
        await().atMost(8,TimeUnit.SECONDS).until(()->db.queryForObject("""
            WITH RECURSIVE blocked(pid) AS (
                SELECT ?::int UNION SELECT a.pid FROM pg_stat_activity a JOIN blocked b ON b.pid=ANY(pg_blocking_pids(a.pid))
            ) SELECT EXISTS(SELECT 1 FROM pg_stat_activity JOIN blocked USING(pid)
                WHERE pid<>? AND query ILIKE '%users%for%update%')
            """,Boolean.class,owner,owner));
    }
    @Test void publishedTv2ContractContainsAll15OperationsAndRequiredConsentFields() throws Exception {
        var spec=body(mvc.perform(get("/v3/api-docs")).andExpect(status().isOk()).andReturn().getResponse());
        var expected=Map.ofEntries(Map.entry("/api/v1/cart",List.of("get")),Map.entry("/api/v1/cart/items",List.of("post")),
            Map.entry("/api/v1/cart/items/{id}",List.of("patch","delete")),Map.entry("/api/v1/admin/vouchers",List.of("get","post")),
            Map.entry("/api/v1/admin/vouchers/{id}",List.of("put")),Map.entry("/api/v1/admin/vouchers/{id}/active",List.of("patch")),
            Map.entry(ROOT+"/delivery-settings",List.of("get")),Map.entry(ROOT+"/delivery-options",List.of("post")),Map.entry(ROOT+"/preview",List.of("post")),
            Map.entry(ROOT+"/orders",List.of("post")),Map.entry(ROOT+"/orders/by-request-key/{requestKey}",List.of("get")),
            Map.entry("/api/v1/admin/checkout/maintenance",List.of("get")),Map.entry("/api/v1/admin/checkout/quotes/cleanup",List.of("post")));
        var exported=spec.deepCopy();var paths=((ObjectNode)exported).putObject("paths");int count=0;
        for(var entry:expected.entrySet())for(String method:entry.getValue()) {
            assertThat(spec.path("paths").path(entry.getKey()).has(method)).as(method+" "+entry.getKey()).isTrue();
            paths.set(entry.getKey(),spec.path("paths").path(entry.getKey()));count++;
        }
        assertThat(count).isEqualTo(15);assertThat(spec.path("paths").has("/api/v1/vouchers/preview")).isFalse();
        var schemas=spec.at("/components/schemas");
        var required=new HashSet<String>();schemas.path("CheckoutOrderRequest").path("required").forEach(v->required.add(v.asText()));
        assertThat(required).contains("requestKey","quoteId","deliveryMethod","cartItemIds","expectedQuote","paymentMethod","shippingAddress");
        var expectedRequired=new HashSet<String>();schemas.path("ExpectedQuote").path("required").forEach(v->expectedRequired.add(v.asText()));
        assertThat(expectedRequired).contains("items","discountAmount","shippingFee","totalDue");
        assertThat(schemas.path("CleanupRequest").path("required").get(0).asText()).isEqualTo("dryRun");
        Files.writeString(Path.of("target/tv2-openapi.json"),json.writerWithDefaultPrettyPrinter().writeValueAsString(exported));
    }
}
