package com.laptopstore.checkout.delivery;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.laptopstore.auth.SessionHttpTestSupport;
import java.time.Clock;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.*;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Import(GoogleDeliveryPostgresIT.Config.class)
@TestPropertySource(properties={"app.delivery.provider=GOOGLE","app.delivery.google.api-key=synthetic-google-contract-key-only-12345","app.delivery.google.origin-place-id=ChIJ_SYNTHETIC_ORIGIN"})
class GoogleDeliveryPostgresIT extends SessionHttpTestSupport {
    private static final GoogleMapsStub upstream=createStub();
    private static GoogleMapsStub createStub(){try{return new GoogleMapsStub();}catch(Exception failure){throw new ExceptionInInitializerError(failure);}}
    @TestConfiguration(proxyBeanMethods=false) static class Config {
        @Bean @Primary RoadDistanceProvider localGoogle(){
            var settings=new GoogleDeliverySettings(GoogleMapsStub.KEY,"ChIJ_SYNTHETIC_ORIGIN",1000,1000,10000,2);
            var provider=new GoogleRoadDistanceProvider(settings,new GoogleMapsClient(settings,upstream.geocodeUri(),upstream.routesUri()),new GoogleRequestBudget(1000,10000,Clock.systemUTC()));
            return address->{assertThat(TransactionSynchronizationManager.isActualTransactionActive()).as("No network under checkout transaction locks").isFalse();return provider.resolve(address);};
        }
    }
    @AfterAll static void stop(){upstream.close();}
    private static final String ROOT="/api/v1/checkout",ADDRESS="227 Nguyễn Văn Cừ, Phường Chợ Quán, TP.HCM";
    private MockHttpServletResponse a,b;
    private long buyer,line;
    @BeforeEach void fixture() throws Exception {
        upstream.reset();upstream.route="{\"routes\":[{\"distanceMeters\":5001}]}";
        a=signIn(true);b=registerOtherUser();buyer=body(a).at("/user/id").asLong();String tag=UUID.randomUUID().toString().replace("-","").substring(0,12).toUpperCase();
        long product=db.queryForObject("INSERT INTO products(brand_id,name,slug) SELECT id,'Google contract laptop',? FROM brands ORDER BY id LIMIT 1 RETURNING id",Long.class,"google-"+tag.toLowerCase());
        long variant=db.queryForObject("INSERT INTO product_variants(product_id,sku,cpu_id,ram_gb,ssd_gb,gpu_id,color,list_price,warranty_months) SELECT ?,?,cpu_id,16,512,gpu_id,'Silver',20000000,24 FROM product_variants ORDER BY id LIMIT 1 RETURNING id",Long.class,product,"GOOGLE_"+tag);
        db.update("INSERT INTO stock_movements(variant_id,kind,delta,reason,actor_id) VALUES (?,'ADJUSTMENT',2,'Synthetic Google fixture',?)",variant,buyer);
        line=db.queryForObject("INSERT INTO cart_items(user_id,variant_id,quantity) VALUES (?,?,1) RETURNING id",Long.class,buyer,variant);
    }
    private MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request,MockHttpServletResponse actor) throws Exception{var csrf=actor.getCookie(CSRF);return request.secure(true).cookie(csrf).header(HEADER,csrf.getValue()).header("Authorization","Bearer "+access(actor)).contentType("application/json");}
    private ObjectNode input() throws Exception{
        var quote=body(mvc.perform(as(post(ROOT+"/preview"),a).content(json.writeValueAsBytes(Map.of("cartItemIds",List.of(line),"shippingAddress",ADDRESS,"deliveryMethod","STANDARD")))).andExpect(status().isOk()).andReturn().getResponse());
        assertThat(quote.path("shippingFee").asLong()).isEqualTo(23000);assertThat(quote.at("/delivery/distanceMeters").isNull()).isTrue();
        var input=json.createObjectNode();input.put("quoteId",quote.path("quoteId").asText());input.put("requestKey",UUID.randomUUID().toString());input.putArray("cartItemIds").add(line);input.put("recipientName","Khách Google");input.put("recipientPhone","0901234567");input.put("shippingAddress",ADDRESS);input.put("deliveryMethod","STANDARD");input.put("paymentMethod","COD");
        var expected=input.putObject("expectedQuote");for(var field:List.of("discountAmount","shippingFee","totalDue"))expected.set(field,quote.get(field));var items=expected.putArray("items");for(var item:quote.path("items")){var row=items.addObject();for(var field:List.of("cartItemId","variantId","quantity","unitPrice"))row.set(field,item.get(field));}return input;
    }
    @Test void settingsContainNoKeyAndTransientOptionsUseRoadDistance() throws Exception {
        String settings=mvc.perform(as(get(ROOT+"/delivery-settings"),a)).andExpect(status().isOk()).andExpect(jsonPath("$.provider").value("GOOGLE")).andExpect(jsonPath("$.destinations").isEmpty()).andReturn().getResponse().getContentAsString();assertThat(settings).doesNotContain(GoogleMapsStub.KEY,"ChIJ_SYNTHETIC_ORIGIN");
        mvc.perform(as(post(ROOT+"/delivery-options"),a).content(json.writeValueAsBytes(Map.of("shippingAddress",ADDRESS)))).andExpect(status().isOk()).andExpect(jsonPath("$.options[1].fee").value(23000)).andExpect(jsonPath("$.options[1].distanceMeters").value(5001));assertThat(upstream.requests).hasSize(2);
    }
    @Test void quoteAndOrderPersistMerchantFeeButNoGoogleContentAndPlaceCallsNoUpstream() throws Exception {
        var input=input();int calls=upstream.requests.size();upstream.geocodeStatus=500;
        var created=body(mvc.perform(as(post(ROOT+"/orders"),a).content(json.writeValueAsBytes(input))).andExpect(status().isOk()).andExpect(jsonPath("$.shippingFee").value(23000)).andExpect(jsonPath("$.totalDue").value(20023000)).andReturn().getResponse());
        assertThat(upstream.requests).hasSize(calls);assertThat(created.at("/delivery/distanceMeters").isNull()).isTrue();
        long id=created.path("id").asLong();String stored=db.queryForObject("SELECT delivery_snapshot::text FROM orders WHERE id=?",String.class,id);assertThat(stored).contains("GOOGLE").doesNotContain("5001","ChIJ_","formatted_address","geometry");
        String quote=db.queryForObject("SELECT payload::text FROM checkout_quotes WHERE id=?",String.class,UUID.fromString(input.path("quoteId").asText()));assertThat(quote).doesNotContain("5001","ChIJ_","formatted_address","geometry");
        mvc.perform(as(get("/api/v1/orders/"+id),a)).andExpect(status().isOk()).andExpect(jsonPath("$.shippingFee").value(23000));
        mvc.perform(as(post(ROOT+"/orders"),a).content(json.writeValueAsBytes(input))).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id));assertThat(upstream.requests).hasSize(calls);
    }
    @Test void forgedFeeAndWrongOwnerFailWithoutConsumingQuoteOrCart() throws Exception {
        var input=input();((ObjectNode)input.get("expectedQuote")).put("shippingFee",0).put("totalDue",20000000);
        mvc.perform(as(post(ROOT+"/orders"),a).content(json.writeValueAsBytes(input))).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CHECKOUT_QUOTE_CHANGED"));
        mvc.perform(as(post(ROOT+"/orders"),b).content(json.writeValueAsBytes(input))).andExpect(status().isNotFound());
        assertThat(db.queryForObject("SELECT count(*) FROM orders WHERE user_id=?",Long.class,buyer)).isZero();assertThat(db.queryForObject("SELECT count(*) FROM cart_items WHERE id=?",Long.class,line)).isEqualTo(1);
    }
    @Test void providerFailureHasNullFeeAndPickupWorksWithoutAnotherNetworkCall() throws Exception {
        upstream.geocode="{\"status\":\"OVER_QUERY_LIMIT\"}";
        mvc.perform(as(post(ROOT+"/delivery-options"),a).content(json.writeValueAsBytes(Map.of("shippingAddress",ADDRESS)))).andExpect(status().isOk()).andExpect(jsonPath("$.options[0].available").value(true)).andExpect(jsonPath("$.options[1].available").value(false)).andExpect(jsonPath("$.options[1].fee").isEmpty());
        mvc.perform(as(post(ROOT+"/preview"),a).content(json.writeValueAsBytes(Map.of("cartItemIds",List.of(line),"shippingAddress",ADDRESS,"deliveryMethod","STANDARD")))).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DELIVERY_UNAVAILABLE"));int calls=upstream.requests.size();
        mvc.perform(as(post(ROOT+"/preview"),a).content(json.writeValueAsBytes(Map.of("cartItemIds",List.of(line),"deliveryMethod","PICKUP")))).andExpect(status().isOk()).andExpect(jsonPath("$.shippingFee").value(0));assertThat(upstream.requests).hasSize(calls);
        assertThat(db.queryForObject("SELECT count(*) FROM orders WHERE user_id=?",Long.class,buyer)).isZero();
    }
}
