package com.laptopstore.checkout;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.laptopstore.auth.SessionHttpTestSupport;
import com.laptopstore.order.port.OrderClock;
import com.laptopstore.payment.port.PaymentClock;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class QrCheckoutPostgresIT extends SessionHttpTestSupport {
    private static final String ROOT="/api/v1/checkout",ORIGIN="227 Nguyễn Văn Cừ, TP.HCM";
    @MockitoBean OrderClock orderClock;
    @MockitoBean PaymentClock paymentClock;
    private final AtomicReference<Instant> now=new AtomicReference<>();
    private Instant day;
    private MockHttpServletResponse a,b,admin;
    private long buyer,otherBuyer,variant,line,otherLine;

    @BeforeEach void fixture() throws Exception {
        day=Instant.now().plus(2,ChronoUnit.DAYS).truncatedTo(ChronoUnit.DAYS);
        now.set(day.plus(3,ChronoUnit.HOURS)); //10:00 VN, safely future relative to SQL inventory clock.
        when(orderClock.now()).thenAnswer(i->now.get());when(paymentClock.now()).thenAnswer(i->now.get());
        a=signIn(true);b=registerOtherUser();admin=registerOtherUser();buyer=body(a).at("/user/id").asLong();otherBuyer=body(b).at("/user/id").asLong();
        long adminId=body(admin).at("/user/id").asLong();db.update("UPDATE users SET role='ADMIN' WHERE id=?",adminId);
        String tag=UUID.randomUUID().toString().replace("-","").substring(0,12);
        long product=db.queryForObject("INSERT INTO products(brand_id,name,slug) SELECT id,'QR Laptop',? FROM brands ORDER BY id LIMIT 1 RETURNING id",Long.class,"qr-"+tag);
        variant=db.queryForObject("""
            INSERT INTO product_variants(product_id,sku,cpu_id,ram_gb,ssd_gb,gpu_id,color,list_price,warranty_months)
            SELECT ?,?,cpu_id,16,512,gpu_id,'Silver',20000000,24 FROM product_variants ORDER BY id LIMIT 1 RETURNING id
            """,Long.class,product,"QR_"+tag.toUpperCase());
        db.update("INSERT INTO stock_movements(variant_id,kind,delta,reason,actor_id) VALUES (?,'ADJUSTMENT',1,'QR checkout fixture',?)",variant,adminId);
        line=cartLine(buyer,variant);otherLine=cartLine(otherBuyer,variant);
    }
    private long cartLine(long user,long sku){return db.queryForObject("INSERT INTO cart_items(user_id,variant_id,quantity) VALUES (?,?,1) RETURNING id",Long.class,user,sku);}
    private MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request,MockHttpServletResponse actor) throws Exception {
        var csrf=actor.getCookie(CSRF);return request.secure(true).cookie(csrf).header(HEADER,csrf.getValue()).header("Authorization","Bearer "+access(actor)).contentType("application/json");
    }
    private JsonNode quote(MockHttpServletResponse actor,List<Long> ids) throws Exception {
        return body(mvc.perform(as(post(ROOT+"/preview"),actor).content(json.writeValueAsBytes(Map.of("cartItemIds",ids,"deliveryMethod","PICKUP","shippingAddress",ORIGIN))))
            .andExpect(status().isOk()).andReturn().getResponse());
    }
    private ObjectNode input(MockHttpServletResponse actor,List<Long> ids) throws Exception {
        var q=quote(actor,ids);var input=json.createObjectNode();input.put("requestKey",UUID.randomUUID().toString());input.put("quoteId",q.path("quoteId").asText());input.put("deliveryMethod","PICKUP");
        var selected=input.putArray("cartItemIds");ids.forEach(selected::add);input.put("recipientName","Khách QR");input.put("recipientPhone","0901234567");input.put("shippingAddress",ORIGIN);input.put("paymentMethod","QR");
        var expected=input.putObject("expectedQuote");for(var field:List.of("discountAmount","shippingFee","totalDue"))expected.set(field,q.get(field));
        var items=expected.putArray("items");for(var item:q.path("items")){var row=items.addObject();for(var field:List.of("cartItemId","variantId","quantity","unitPrice"))row.set(field,item.get(field));}return input;
    }
    private ResultActions place(MockHttpServletResponse actor,ObjectNode input) throws Exception {return mvc.perform(as(post(ROOT+"/orders"),actor).content(json.writeValueAsBytes(input)));}
    private JsonNode create(ObjectNode input) throws Exception {return body(place(a,input).andExpect(status().isOk()).andReturn().getResponse());}
    private int available(){return db.queryForObject("SELECT available_qty FROM sku_inventory WHERE variant_id=?",Integer.class,variant);}
    private void unchanged(){assertThat(db.queryForObject("SELECT count(*) FROM orders WHERE user_id=?",Long.class,buyer)).isZero();assertThat(db.queryForObject("SELECT count(*) FROM cart_items WHERE id=?",Long.class,line)).isEqualTo(1);assertThat(available()).isEqualTo(1);}

    @Test void createsQrAndReservesBeforeReturningWithoutPhysicalExport() throws Exception {
        var input=input(a,List.of(line));var created=create(input);
        assertThat(created.path("paymentMethod").asText()).isEqualTo("QR");assertThat(created.path("paymentStatus").asText()).isEqualTo("UNPAID");assertThat(created.path("status").asText()).isEqualTo("PENDING");
        assertThat(Instant.parse(created.path("createdAt").asText())).isEqualTo(now.get());
        assertThat(Instant.parse(created.path("payBy").asText())).isEqualTo(now.get().plusSeconds(900));assertThat(Instant.parse(created.path("holdUntil").asText())).isEqualTo(now.get().plusSeconds(1800));
        assertThat(created.path("transferCode").asText()).startsWith("LT");assertThat(created.path("delivery").path("method").asText()).isEqualTo("PICKUP");assertThat(available()).isZero();
        assertThat(db.queryForObject("SELECT count(*) FROM stock_movements WHERE order_id=?",Long.class,created.path("id").asLong())).isZero();
        assertThat(db.queryForObject("SELECT count(*) FROM cart_items WHERE id=?",Long.class,line)).isZero();
    }
    @Test void previewAdvertisesHoursAndBoundaryFailureDoesNotConsumeQuote() throws Exception {
        now.set(day.plus(1,ChronoUnit.HOURS));assertThat(quote(a,List.of(line)).path("availablePaymentMethods").toString()).contains("QR"); //08:00
        var input=input(a,List.of(line));now.set(day.plus(13,ChronoUnit.HOURS).plusSeconds(1800));
        assertThat(quote(a,List.of(line)).path("availablePaymentMethods").toString()).doesNotContain("QR");
        //Fresh quote at closing: hours error rather than an old quote TTL error.
        input=input(a,List.of(line));place(a,input).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("QR_OUTSIDE_HOURS"));unchanged();
        assertThat(db.queryForObject("SELECT order_id FROM checkout_quotes WHERE id=?",Long.class,UUID.fromString(input.path("quoteId").asText()))).isNull();
    }
    @Test void replayAndRecoveryKeepSameTermsOutsideHoursAndAfterExpiry() throws Exception {
        var input=input(a,List.of(line));var created=create(input);now.set(day.plus(14,ChronoUnit.HOURS));
        var replay=body(place(a,input).andExpect(status().isOk()).andReturn().getResponse());assertThat(replay.get("id")).isEqualTo(created.get("id"));assertThat(replay.get("payBy")).isEqualTo(created.get("payBy"));assertThat(replay.get("transferCode")).isEqualTo(created.get("transferCode"));
        mvc.perform(as(get(ROOT+"/orders/by-request-key/"+input.path("requestKey").asText()),a)).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(created.path("id").asLong()));
        var changed=input.deepCopy();changed.put("paymentMethod","COD");place(a,changed).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CHECKOUT_REQUEST_KEY_REUSED"));
    }
    @Test void twoCustomersCannotReserveLastSku() throws Exception {
        var first=input(a,List.of(line));var second=input(b,List.of(otherLine));var pool=Executors.newFixedThreadPool(2);
        try{var results=pool.invokeAll(List.<Callable<MockHttpServletResponse>>of(()->place(a,first).andReturn().getResponse(),()->place(b,second).andReturn().getResponse()));var statuses=new ArrayList<Integer>();for(var f:results)statuses.add(f.get(10,TimeUnit.SECONDS).getStatus());assertThat(statuses).containsExactlyInAnyOrder(200,409);}
        finally{pool.shutdownNow();}assertThat(available()).isZero();
        assertThat(db.queryForObject("SELECT count(*) FROM orders WHERE user_id IN (?,?)",Long.class,buyer,otherBuyer)).isEqualTo(1);
    }
    @Test void sameKeyConcurrentQrReturnsOneOrderAndOneReservation() throws Exception {
        var input=input(a,List.of(line));var pool=Executors.newFixedThreadPool(2);
        try{var results=pool.invokeAll(List.<Callable<MockHttpServletResponse>>of(()->place(a,input).andReturn().getResponse(),()->place(a,input).andReturn().getResponse()));
            var one=results.get(0).get(10,TimeUnit.SECONDS);var two=results.get(1).get(10,TimeUnit.SECONDS);assertThat(one.getStatus()).isEqualTo(200);assertThat(two.getStatus()).isEqualTo(200);assertThat(body(one).get("id")).isEqualTo(body(two).get("id"));assertThat(body(one).get("holdUntil")).isEqualTo(body(two).get("holdUntil"));
        }finally{pool.shutdownNow();}assertThat(available()).isZero();assertThat(db.queryForObject("SELECT count(*) FROM orders WHERE user_id=?",Long.class,buyer)).isEqualTo(1);
    }
    @Test void qrVoucherLastUseRaceDoesNotLeaveAReservationForTheLoser() throws Exception {
        db.update("INSERT INTO stock_movements(variant_id,kind,delta,reason,actor_id) VALUES (?,'ADJUSTMENT',1,'QR quota fixture',?)",variant,buyer);
        String voucher="QR"+UUID.randomUUID().toString().replace("-","").substring(0,12).toUpperCase();
        db.update("INSERT INTO vouchers(code,discount_type,discount_value,min_subtotal,usage_limit,starts_at,ends_at) VALUES (?,'FIXED',1000000,0,1,clock_timestamp()-interval '1 day',clock_timestamp()+interval '7 days')",voucher);
        var inputs=List.of(input(a,List.of(line)),input(b,List.of(otherLine)));var actors=List.of(a,b);var lines=List.of(line,otherLine);
        for(int i=0;i<2;i++){var q=body(mvc.perform(as(post(ROOT+"/preview"),actors.get(i)).content(json.writeValueAsBytes(Map.of("cartItemIds",List.of(lines.get(i)),"voucherCode",voucher,"deliveryMethod","PICKUP","shippingAddress",ORIGIN)))).andExpect(status().isOk()).andReturn().getResponse());inputs.get(i).put("quoteId",q.path("quoteId").asText());inputs.get(i).put("voucherCode",voucher);((ObjectNode)inputs.get(i).get("expectedQuote")).set("discountAmount",q.get("discountAmount"));((ObjectNode)inputs.get(i).get("expectedQuote")).set("totalDue",q.get("totalDue"));}
        var pool=Executors.newFixedThreadPool(2);try{var results=pool.invokeAll(List.<Callable<MockHttpServletResponse>>of(()->place(a,inputs.get(0)).andReturn().getResponse(),()->place(b,inputs.get(1)).andReturn().getResponse()));var statuses=new ArrayList<Integer>();for(var result:results){var response=result.get(10,TimeUnit.SECONDS);statuses.add(response.getStatus());if(response.getStatus()!=200)assertThat(body(response).path("code").asText()).isEqualTo("VOUCHER_LIMIT_REACHED");}assertThat(statuses).containsExactlyInAnyOrder(200,409);}finally{pool.shutdownNow();}
        assertThat(available()).isEqualTo(1);assertThat(db.queryForObject("SELECT count(*) FROM cart_items WHERE user_id IN (?,?)",Long.class,buyer,otherBuyer)).isEqualTo(1);
    }
    @Test void pendingQrBlocksNewAttemptButExpiredOldQrIsCleanedBeforeStockCheck() throws Exception {
        var created=create(input(a,List.of(line)));long nextLine=cartLine(buyer,variant);
        //Preview cannot quote a held last SKU, so replenish one fixture unit before the second attempt.
        db.update("INSERT INTO stock_movements(variant_id,kind,delta,reason,actor_id) VALUES (?,'ADJUSTMENT',1,'QR pending fixture',?)",variant,buyer);
        var next=input(a,List.of(nextLine));place(a,next).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PENDING_QR_EXISTS"));
        now.set(now.get().plusSeconds(1801));next=input(a,List.of(nextLine));
        db.update("INSERT INTO stock_movements(variant_id,kind,delta,reason,actor_id) VALUES (?,'ADJUSTMENT',-1,'Force cleanup before stock check',?)",variant,buyer);
        var replacement=create(next);
        assertThat(replacement.get("id")).isNotEqualTo(created.get("id"));assertThat(db.queryForObject("SELECT status FROM orders WHERE id=?",String.class,created.path("id").asLong())).isEqualTo("CANCELLED");
        assertThat(available()).isZero();
    }
    @Test void rollbackLeavesAllCartLinesAndNoPartialHold() throws Exception {
        long second=db.queryForObject("INSERT INTO product_variants(product_id,sku,cpu_id,ram_gb,ssd_gb,gpu_id,color,list_price,warranty_months) SELECT product_id,sku||'_B',cpu_id,32,512,gpu_id,color,list_price,warranty_months FROM product_variants WHERE id=? RETURNING id",Long.class,variant);
        db.update("INSERT INTO stock_movements(variant_id,kind,delta,reason,actor_id) VALUES (?,'ADJUSTMENT',1,'QR partial fixture',?)",second,buyer);long secondLine=cartLine(buyer,second);
        var input=input(a,List.of(line,secondLine));db.update("INSERT INTO stock_movements(variant_id,kind,delta,reason,actor_id) VALUES (?,'ADJUSTMENT',-1,'QR stock reduced',?)",second,buyer);
        place(a,input).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("STOCK_UNAVAILABLE"));unchanged();assertThat(db.queryForObject("SELECT count(*) FROM cart_items WHERE id=?",Long.class,secondLine)).isEqualTo(1);
    }
    @Test void reportAndReloadDoNotConfirmPaymentOrExtendDeadlinesAndRejectOtherOwner() throws Exception {
        var created=create(input(a,List.of(line)));long id=created.path("id").asLong();String url="/api/v1/orders/"+id+"/payment";
        mvc.perform(as(get(url),b)).andExpect(status().isForbidden());mvc.perform(as(post(url+"/report"),b)).andExpect(status().isForbidden());
        mvc.perform(as(get(url),a)).andExpect(status().isOk()).andExpect(jsonPath("$.qrVisible").value(true)).andExpect(jsonPath("$.bankInfo.accountNumber").isNotEmpty());
        var report=body(mvc.perform(as(post(url+"/report"),a)).andExpect(status().isOk()).andExpect(jsonPath("$.alreadyReported").value(false)).andReturn().getResponse());
        assertThat(report.get("payBy")).isEqualTo(created.get("payBy"));assertThat(report.get("holdUntil")).isEqualTo(created.get("holdUntil"));assertThat(report.path("paymentStatus").asText()).isNotEqualTo("PAID");
        mvc.perform(as(post(url+"/report"),a)).andExpect(status().isOk()).andExpect(jsonPath("$.alreadyReported").value(true));
        mvc.perform(as(get(url),a)).andExpect(status().isOk()).andExpect(jsonPath("$.qrVisible").value(false)).andExpect(jsonPath("$.canCancelUnpaid").value(false));
    }
    @Test void payByHidesInvitationAndHoldExpiryCancelsWithoutRecreatingOrder() throws Exception {
        var created=create(input(a,List.of(line)));long id=created.path("id").asLong();now.set(now.get().plusSeconds(900));
        mvc.perform(as(get("/api/v1/orders/"+id+"/payment"),a)).andExpect(status().isOk()).andExpect(jsonPath("$.qrVisible").value(false));
        mvc.perform(as(post("/api/v1/orders/"+id+"/payment/report"),a)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("QR_PAYBY_EXPIRED"));
        now.set(now.get().plusSeconds(900));mvc.perform(as(post("/api/v1/admin/payments/expire-overdue"),admin)).andExpect(status().isOk());
        assertThat(db.queryForObject("SELECT status FROM orders WHERE id=?",String.class,id)).isEqualTo("CANCELLED");assertThat(available()).isEqualTo(1);
    }
    @Test void paidQrPickupDoesNotCollectAgainAndPreservesPaidAt() throws Exception {
        var created=create(input(a,List.of(line)));long id=created.path("id").asLong();
        mvc.perform(as(post("/api/v1/admin/orders/"+id+"/pickup"),admin)).andExpect(status().isConflict());
        var detail=body(mvc.perform(as(get("/api/v1/orders/"+id+"/payment"),a)).andReturn().getResponse());
        var tx=body(mvc.perform(as(post("/api/v1/admin/payments/transactions"),admin).content(json.writeValueAsBytes(Map.of("receivingAccount",detail.at("/bankInfo/receivingAccount").asText(),"bankReference",UUID.randomUUID().toString(),"amount",20000000,"creditedAt",now.get().toString(),"content",created.path("transferCode").asText())))).andExpect(status().isCreated()).andReturn().getResponse());
        mvc.perform(as(post("/api/v1/admin/payments/orders/"+id+"/verify"),admin).content("{\"transactionIds\":["+tx.path("id").asLong()+"]}")).andExpect(status().isOk()).andExpect(jsonPath("$.paymentStatus").value("PAID"));
        var paidAt=db.queryForObject("SELECT paid_at FROM orders WHERE id=?",java.sql.Timestamp.class,id);now.set(now.get().plusSeconds(10));
        mvc.perform(as(post("/api/v1/admin/orders/"+id+"/pickup"),admin)).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DELIVERED")).andExpect(jsonPath("$.paymentStatus").value("PAID")).andExpect(jsonPath("$.items[0].warrantyStartsOn").isNotEmpty());
        assertThat(db.queryForObject("SELECT paid_at FROM orders WHERE id=?",java.sql.Timestamp.class,id)).isEqualTo(paidAt);
        assertThat(db.queryForObject("SELECT count(*) FROM stock_movements WHERE order_id=? AND kind='EXPORT'",Long.class,id)).isEqualTo(1);
        mvc.perform(as(post("/api/v1/admin/orders/"+id+"/pickup"),admin)).andExpect(status().isConflict());
    }
    @Test void closingWhileWaitingForSkuRejectsQrAndRollsBack() throws Exception {
        now.set(day.plus(13,ChronoUnit.HOURS).plusSeconds(1799));var input=input(a,List.of(line));
        var pool=Executors.newSingleThreadExecutor();try(var locker=db.getDataSource().getConnection()){
            locker.setAutoCommit(false);int pid;try(var stmt=locker.createStatement();var rs=stmt.executeQuery("SELECT pg_backend_pid()")){rs.next();pid=rs.getInt(1);}
            try(var stmt=locker.prepareStatement("SELECT id FROM product_variants WHERE id=? FOR UPDATE")){stmt.setLong(1,variant);stmt.executeQuery().close();}
            var future=pool.submit(()->place(a,input).andReturn().getResponse());boolean blocked=false;long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
            while(System.nanoTime()<until){if(Boolean.TRUE.equals(db.queryForObject("SELECT exists(SELECT 1 FROM pg_stat_activity WHERE ?=ANY(pg_blocking_pids(pid)))",Boolean.class,pid))){blocked=true;break;}Thread.sleep(20);}
            assertThat(blocked).as("checkout must actually wait for SKU before clock moves").isTrue();now.set(now.get().plusSeconds(1));locker.commit();
            var response=future.get(10,TimeUnit.SECONDS);assertThat(response.getStatus()).isEqualTo(400);assertThat(body(response).path("code").asText()).isEqualTo("QR_OUTSIDE_HOURS");
        }finally{pool.shutdownNow();}unchanged();
    }
}
