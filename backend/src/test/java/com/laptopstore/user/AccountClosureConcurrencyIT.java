package com.laptopstore.user;

import com.laptopstore.user.api.UserAccountApi;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.test.web.servlet.ResultActions;

import static com.laptopstore.user.ClosureFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Import(ClosureFixtures.class)
class AccountClosureConcurrencyIT extends AdminHttpTestSupport {
    @Autowired TransactionTemplate tx;
    @Autowired UserAccountApi accounts;

    @Test
    void unfinishedOrdersAndRefundOnCancelledOrderPreserveBothAccountAndSessions() throws Exception {
        for (String state : List.of("PENDING", "CONFIRMED", "SHIPPING", "RETURNING")) {
            var orderId = order(db, customerId, state);
            closeAccount(customerId).andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("USER_HAS_PENDING_ORDERS"));
            me(customer).andExpect(status().isOk());
            db.update("update orders set status = 'RETURNED' where id = ?", orderId);
        }
        pendingRefund(db, order(db, customerId, "CANCELLED"), adminId);
        closeAccount(customerId).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("USER_HAS_PENDING_REFUND"));
        me(customer).andExpect(status().isOk());
        refresh(customer).andExpect(status().isOk());
    }

    @Test
    void softDeleteRetainsEmailAndHistoryAndRestoreNeverReactivatesOldSessions() throws Exception {
        var second = signIn(false);
        var other = registerOtherUser();
        pendingRefund(db, order(db, id(other), "CANCELLED"), adminId);
        order(db, customerId, "DELIVERED");
        order(db, customerId, "RETURNED");
        order(db, customerId, "CANCELLED");
        closeAccount(customerId).andExpect(status().isNoContent()).andExpect(content().string(""));
        var first = asAdmin(get(USERS + "/" + customerId)).andExpect(status().isOk())
                .andExpect(jsonPath("$.deletedAt").isString()).andReturn().getResponse();
        when(clock.instant()).thenReturn(Instant.parse("2026-12-25T00:01:00Z"));
        closeAccount(customerId).andExpect(status().isNoContent());
        asAdmin(get(USERS + "/" + customerId)).andExpect(jsonPath("$.deletedAt").value(body(first).get("deletedAt").asText()));
        me(other).andExpect(status().isOk());
        me(customer).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("SESSION_REVOKED"));
        attemptLogin().andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
        mvc.perform(withCsrf(post("/api/v1/auth/register")).contentType("application/json").content(json.writeValueAsBytes(
                        Map.of("email", " " + email + " ", "password", password, "fullName", "An", "phone", "012345678"))))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("EMAIL_EXISTS"));
        restore(customerId).andExpect(status().isNoContent());
        restore(customerId).andExpect(status().isNoContent());
        assertThat(db.queryForObject("select count(*) from orders where user_id = ?", Integer.class, customerId)).isEqualTo(3);
        assertThat(db.queryForObject("select count(*) from auth_sessions where user_id = ? and revoked_at is null",
                Integer.class, customerId)).isZero();
        me(signIn(false)).andExpect(status().isOk());
        for (var old : List.of(customer, second)) {
            me(old).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("SESSION_REVOKED"));
            refresh(old).andExpect(status().isUnauthorized());
        }
    }

    @Test
    void sessionRevocationFailureRollsBackDeletion() throws Exception {
        db.execute("""
                create function block_closure() returns trigger language plpgsql as $$
                begin raise exception 'rollback' using errcode = 'P0701'; end $$
                """);
        try {
            db.execute("""
                    create trigger fail_closure before update on auth_sessions
                    for each row when (new.user_id = %d and new.revoked_at is not null)
                    execute function block_closure()
                    """.formatted(customerId));
            var result = closeAccount(customerId).andExpect(status().isInternalServerError())
                    .andExpect(jsonPath("$.code").value("INTERNAL_ERROR")).andReturn();
            assertThat(body(result.getResponse()).toString()).doesNotContain("rollback", "P0701");
            var cause = NestedExceptionUtils.getMostSpecificCause(result.getResolvedException());
            assertThat(cause).isInstanceOf(SQLException.class);
            assertThat(((SQLException) cause).getSQLState()).isEqualTo("P0701");
        } finally {
            db.execute("drop trigger if exists fail_closure on auth_sessions");
            db.execute("drop function block_closure()");
        }
        me(customer).andExpect(status().isOk());
        refresh(customer).andExpect(status().isOk());
    }

    @Test
    void checkoutFirstForcesClosureToReadTheCommittedOrder() throws Exception {
        try (var pool = Executors.newSingleThreadExecutor()) {
            var result = tx.execute(status -> {
                assertThat(checkout()).isTrue();
                var close = pool.submit(() -> closeAccount(customerId));
                awaitUserLocks(1);
                return close;
            });
            result.get(20, TimeUnit.SECONDS).andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("USER_HAS_PENDING_ORDERS"));
        }
        me(customer).andExpect(status().isOk());
    }

    @Test
    void closureFirstRejectsWaitingCheckoutLoginAndRefresh() throws Exception {
        try (var pool = Executors.newFixedThreadPool(3)) {
            var results = tx.execute(status -> {
                try {
                    // Join the caller's transaction so the account lock remains held after the endpoint returns.
                    closeAccount(customerId).andExpect(status().isNoContent());
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
                var login = pool.submit(this::attemptLogin);
                var rotate = pool.submit(() -> refresh(customer));
                var order = pool.submit(() -> tx.execute(s -> checkout()));
                awaitUserLocks(3);
                return new Contenders(login, rotate, order);
            });
            results.login.get(20, TimeUnit.SECONDS).andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
            results.refresh.get(20, TimeUnit.SECONDS).andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"));
            assertThat(results.order.get(20, TimeUnit.SECONDS)).isFalse();
        }
        assertThat(db.queryForObject("select count(*) from orders where user_id = ?", Integer.class, customerId)).isZero();
    }

    // TV2 checkout stand-in. The real checkout must re-read and lock the buyer in its own order transaction.
    private boolean checkout() {
        if (accounts.lockForSession(customerId).isEmpty()) return false;
        order(db, customerId, "PENDING");
        return true;
    }

    private void awaitUserLocks(int count) {
        var pid = db.queryForObject("select pg_backend_pid()", Integer.class);
        await().atMost(20, TimeUnit.SECONDS).until(() -> db.queryForObject("""
                with recursive blocked(pid) as (
                    select ?::int union
                    select a.pid from pg_stat_activity a join blocked b on b.pid = any(pg_blocking_pids(a.pid))
                )
                select count(*) from pg_stat_activity join blocked using(pid)
                where pid <> ? and query ilike '%users%for%update%'
                """, Integer.class, pid, pid) == count);
    }

    private record Contenders(Future<ResultActions> login, Future<ResultActions> refresh, Future<Boolean> order) {}
}
