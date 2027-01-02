package com.laptopstore.checkout;

import com.laptopstore.auth.SessionHttpTestSupport;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@TestPropertySource(properties={"app.checkout.cleanup.batch-size=2", "app.delivery.google.api-key=never-expose-this-key", "app.delivery.google.origin-place-id=private-store-id"})
class QuoteMaintenancePostgresIT extends SessionHttpTestSupport {
    @org.springframework.beans.factory.annotation.Autowired com.laptopstore.checkout.repository.CheckoutQuoteRepository quotes;
    private static final String ROOT="/api/v1/admin/checkout";
    private MockHttpServletResponse admin, customer;
    private long userId;
    @BeforeEach void fixture() throws Exception {
        customer=signIn(true);admin=registerOtherUser();userId=body(customer).at("/user/id").asLong();
        db.update("UPDATE users SET role='ADMIN' WHERE id=?",body(admin).at("/user/id").asLong());
        db.update("DELETE FROM checkout_quotes WHERE order_id IS NULL");
    }
    private MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request,MockHttpServletResponse actor) throws Exception {
        var csrf=actor.getCookie(CSRF);return request.secure(true).cookie(csrf).header(HEADER,csrf.getValue())
            .header("Authorization","Bearer "+access(actor)).contentType("application/json");
    }
    private UUID quote(String expiry) {
        var id=UUID.randomUUID();
        db.update("INSERT INTO checkout_quotes(id,user_id,payload,created_at,expires_at) VALUES (?,?,'{\"shippingAddress\":\"private-customer-address\"}'::jsonb,clock_timestamp()-interval '4 days',clock_timestamp()+(?::interval))",id,userId,expiry);
        return id;
    }
    private ResultActions cleanup(String payload) throws Exception {return mvc.perform(as(post(ROOT+"/quotes/cleanup"),admin).content(payload));}
    private long remaining(){return db.queryForObject("SELECT count(*) FROM checkout_quotes WHERE user_id=?",Long.class,userId);}

    @Test void adminCanInspectAndDryRunWithoutMutatingRowsOrExposingSecrets() throws Exception {
        quote("-25 hours");quote("-26 hours");quote("-27 hours");quote("-1 hour");quote("1 hour");
        var status=body(mvc.perform(as(get(ROOT+"/maintenance"),admin)).andExpect(status().isOk())
            .andExpect(jsonPath("$.eligible").value(3)).andExpect(jsonPath("$.cleanup.retentionHours").value(24))
            .andExpect(jsonPath("$.cleanup.batchSize").value(2)).andExpect(jsonPath("$.cleanup.enabled").value(false))
            .andExpect(jsonPath("$.tariffs.standard.baseFee").value(20000)).andReturn().getResponse());
        assertThat(status.toString()).doesNotContain("never-expose-this-key","private-store-id","private-customer-address","payload","userId");
        cleanup("{\"dryRun\":true}").andExpect(status().isOk()).andExpect(jsonPath("$.eligibleBefore").value(3))
            .andExpect(jsonPath("$.deleted").value(0)).andExpect(jsonPath("$.eligibleAfter").value(3));
        assertThat(remaining()).isEqualTo(5);
        java.nio.file.Files.writeString(java.nio.file.Path.of("target/quote-maintenance-status-evidence.json"),json.writerWithDefaultPrettyPrinter().writeValueAsString(status));
    }
    @Test void cleanupIsBoundedKeepsRecentExpiredAndValidAndCanBeRepeated() throws Exception {
        quote("-25 hours");quote("-26 hours");quote("-27 hours");var recent=quote("-1 hour");var valid=quote("1 hour");
        var result=body(cleanup("{\"dryRun\":false}").andExpect(status().isOk()).andExpect(jsonPath("$.deleted").value(2))
            .andExpect(jsonPath("$.eligibleAfter").value(1)).andReturn().getResponse());
        java.nio.file.Files.writeString(java.nio.file.Path.of("target/quote-maintenance-run-evidence.json"),json.writerWithDefaultPrettyPrinter().writeValueAsString(result));
        assertThat(java.time.Duration.between(java.time.Instant.parse(result.path("cutoff").asText()),java.time.Instant.parse(result.path("scannedAt").asText())).toHours()).isEqualTo(24);
        cleanup("{\"dryRun\":false}").andExpect(status().isOk()).andExpect(jsonPath("$.deleted").value(1));
        cleanup("{\"dryRun\":false}").andExpect(status().isOk()).andExpect(jsonPath("$.deleted").value(0));
        assertThat(remaining()).isEqualTo(2);
        assertThat(db.queryForList("SELECT id FROM checkout_quotes WHERE user_id=?",UUID.class,userId)).containsExactlyInAnyOrder(recent,valid);
        mvc.perform(as(get(ROOT+"/maintenance"),admin)).andExpect(status().isOk()).andExpect(jsonPath("$.lastRun.deleted").value(0));
    }
    @Test void requiresAdminCsrfAndExplicitStrictBoolean() throws Exception {
        mvc.perform(get(ROOT+"/maintenance")).andExpect(status().isUnauthorized());
        mvc.perform(as(get(ROOT+"/maintenance"),customer)).andExpect(status().isForbidden());
        mvc.perform(as(post(ROOT+"/quotes/cleanup"),customer).content("{\"dryRun\":false}")).andExpect(status().isForbidden());
        mvc.perform(post(ROOT+"/quotes/cleanup").secure(true).header("Authorization","Bearer "+access(admin)).contentType("application/json").content("{\"dryRun\":false}")).andExpect(status().isForbidden());
        for(String bad:List.of("", "{}", "{\"dryRun\":null}", "{\"dryRun\":\"false\"}", "{\"dryRun\":0}", "{\"dryRun\":true,\"batchSize\":100000}"))
            cleanup(bad).andExpect(status().isBadRequest());
    }
    @Test void lockedEligibleQuoteIsSkippedWithoutWaitingAndCanBeDeletedLater() throws Exception {
        var locked=quote("-28 hours");quote("-27 hours");quote("-26 hours");
        try(var connection=db.getDataSource().getConnection();var worker=Executors.newSingleThreadExecutor()) {
            connection.setAutoCommit(false);
            try(var statement=connection.prepareStatement("SELECT id FROM checkout_quotes WHERE id=? FOR UPDATE")){statement.setObject(1,locked);statement.executeQuery();}
            var result=worker.submit(()->cleanup("{\"dryRun\":false}").andReturn().getResponse()).get(5,TimeUnit.SECONDS);
            assertThat(result.getStatus()).isEqualTo(200);assertThat(body(result).path("deleted").asInt()).isEqualTo(2);
            assertThat(db.queryForObject("SELECT count(*) FROM checkout_quotes WHERE id=?",Long.class,locked)).isEqualTo(1);
            connection.commit();
        }
        cleanup("{\"dryRun\":false}").andExpect(status().isOk()).andExpect(jsonPath("$.deleted").value(1));
    }
    @Test void concurrentWorkersDeleteDisjointBoundedBatches() throws Exception {
        for(int i=0;i<4;i++)quote("-26 hours");
        var start=new CountDownLatch(1);
        try(var workers=Executors.newFixedThreadPool(2)) {
            Callable<Integer> run=()->{start.await();var response=cleanup("{\"dryRun\":false}").andReturn().getResponse();assertThat(response.getStatus()).isEqualTo(200);return body(response).path("deleted").asInt();};
            var one=workers.submit(run);var two=workers.submit(run);start.countDown();
            assertThat(one.get(10,TimeUnit.SECONDS)).isEqualTo(2);assertThat(two.get(10,TimeUnit.SECONDS)).isEqualTo(2);
        }
        assertThat(remaining()).isZero();
    }
    @Test void cutoffIncludesExactBoundaryAndLeavesTheNextMicrosecondUntouched() {
        var cutoff=java.time.Instant.parse("2025-01-01T00:00:00Z");
        var older=quote("-25 hours");var boundary=quote("-25 hours");var newer=quote("-25 hours");
        for(var entry:Map.of(older,cutoff.minusNanos(1000),boundary,cutoff,newer,cutoff.plusNanos(1000)).entrySet())
            db.update("UPDATE checkout_quotes SET created_at=?::timestamptz-interval '1 hour',expires_at=? WHERE id=?",java.sql.Timestamp.from(entry.getValue()),java.sql.Timestamp.from(entry.getValue()),entry.getKey());
        var tx=new org.springframework.transaction.support.TransactionTemplate(new org.springframework.jdbc.datasource.DataSourceTransactionManager(db.getDataSource()));
        int deleted=tx.execute(s->quotes.deleteUnusedExpired(cutoff,2));
        assertThat(deleted).isEqualTo(2);
        assertThat(db.queryForList("SELECT id FROM checkout_quotes WHERE user_id=?",UUID.class,userId)).containsExactly(newer);
    }
}
