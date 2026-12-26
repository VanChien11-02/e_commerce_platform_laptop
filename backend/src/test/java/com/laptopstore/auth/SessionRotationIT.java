package com.laptopstore.auth;

import com.laptopstore.auth.service.SessionService;
import com.nimbusds.jwt.SignedJWT;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class SessionRotationIT extends SessionHttpTestSupport {
    @Autowired TransactionTemplate tx;
    @Autowired SessionService sessions;

    @Test
    void cleanupRemovesExpiredHistoryOnly() throws Exception {
        var first = signIn(true);
        refresh(first).andExpect(status().isOk());
        when(clock.instant()).thenReturn(START.plusSeconds(1));
        var second = signIn(false);
        refresh(second).andExpect(status().isOk());
        when(clock.instant()).thenReturn(END);
        sessions.removeExpiredHistory();
        assertThat(db.queryForList("select session_id from auth_refresh_history where session_id in (?, ?)",
                UUID.class, sid(first), sid(second))).containsExactly(sid(second));
    }

    @Test
    void internalRevocationsRespectSessionAndTransactionBoundaries() throws Exception {
        var first = signIn(true);
        var second = signIn(false);
        var userId = body(first).at("/user/id").asLong();
        sessions.revokeSession(sid(first));
        me(first).andExpect(status().isUnauthorized());
        me(second).andExpect(status().isOk());
        tx.executeWithoutResult(status -> {
            sessions.revokeForUser(userId);
            status.setRollbackOnly();
        });
        me(second).andExpect(status().isOk());
        sessions.revokeForUser(userId);
        me(second).andExpect(status().isUnauthorized());
    }

    @Test
    void replayRevokesOnlyTheRotatedSessionEvenAfterAnotherRotation() throws Exception {
        var first = signIn(true);
        var other = signIn(false);
        var token = first.getCookie(COOKIE).getValue();
        assertThat(token.matches("[a-zA-Z0-9_-]{43}")).isTrue();
        var hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(token.getBytes(StandardCharsets.US_ASCII)));
        var sid = sid(first);
        assertThat(db.queryForObject("select refresh_token_hash = ? from auth_sessions where id = ?",
                Boolean.class, hash, sid)).isTrue();

        var rotated = refresh(first).andExpect(status().isOk()).andExpect(cookie().doesNotExist(CSRF))
                .andExpect(jsonPath("$.expiresIn").value(900)).andReturn().getResponse();
        checkCookie(rotated, 604800);
        assertThat(sid(rotated)).isEqualTo(sid);
        assertThat(body(rotated).fieldNames()).toIterable().containsOnly("user", "accessToken", "tokenType", "expiresIn");
        assertThat(body(rotated).get("user")).isEqualTo(body(first).get("user"));
        assertThat(access(rotated).equals(access(first))).isFalse();
        assertThat(rotated.getCookie(COOKIE).getValue().equals(token)).isFalse();
        assertThat(db.queryForObject("select token_hash = ? from auth_refresh_history where session_id = ?",
                Boolean.class, hash, sid)).isTrue();
        var third = mvc.perform(write(REFRESH, first.getCookie(CSRF)).cookie(rotated.getCookie(COOKIE)))
                .andExpect(status().isOk()).andReturn().getResponse();
        me(third).andExpect(status().isOk());

        refresh(first).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value("Phiên đăng nhập không hợp lệ."))
                .andExpect(jsonPath("$.fieldErrors").isMap()).andExpect(jsonPath("$.fieldErrors").isEmpty())
                .andExpect(cookie().doesNotExist(COOKIE));
        me(third).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("SESSION_REVOKED"));
        mvc.perform(write(REFRESH, first.getCookie(CSRF)).cookie(third.getCookie(COOKIE)))
                .andExpect(status().isUnauthorized());
        me(other).andExpect(status().isOk());
        refresh(other).andExpect(status().isOk());
    }

    @Test
    void missingAndUnknownTokensDoNotRevokeLiveSessions() throws Exception {
        var login = signIn(true);
        var csrf = login.getCookie(CSRF);
        mvc.perform(write(REFRESH, csrf)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"));
        var unknown = new Cookie(COOKIE, "a".repeat(43));
        mvc.perform(write(REFRESH, csrf).cookie(unknown)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"));
        mvc.perform(write(LOGOUT, csrf).cookie(unknown)).andExpect(status().isNoContent());
        refresh(login).andExpect(status().isOk());
    }

    @Test
    void disabledUserCannotRotate() throws Exception {
        var first = signIn(true);
        db.update("update users set deleted_at = now() where id = ?", body(first).at("/user/id").asLong());
        refresh(first).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"));
    }

    @Test
    void remainingLifetimeIsRoundedDownToWholeSeconds() throws Exception {
        var login = signIn(true);
        when(clock.instant()).thenReturn(END.minusMillis(7300));
        var rotated = refresh(login).andExpect(status().isOk())
                .andExpect(jsonPath("$.expiresIn").value(7)).andReturn().getResponse();
        checkCookie(rotated, 7);
        var claims = SignedJWT.parse(access(rotated)).getJWTClaimsSet();
        assertThat(claims.getExpirationTime().toInstant()).isBeforeOrEqualTo(END);
    }

    @Test
    void lastFractionOfASecondStillDetectsReplayWithoutIssuingZeroLifetimeTokens() throws Exception {
        var login = signIn(true);
        var rotated = refresh(login).andExpect(status().isOk()).andReturn().getResponse();
        when(clock.instant()).thenReturn(END.minusMillis(300));
        mvc.perform(write(REFRESH, login.getCookie(CSRF)).cookie(rotated.getCookie(COOKIE)))
                .andExpect(status().isUnauthorized()).andExpect(cookie().doesNotExist(COOKIE));
        refresh(login).andExpect(status().isUnauthorized());
        assertThat(db.queryForObject("select revoked_at is not null from auth_sessions where id = ?",
                Boolean.class, sid(login))).isTrue();
    }

    @Test
    void cookieAndJwtAreBoundedByOriginalExpiry() throws Exception {
        var login = signIn(true);
        when(clock.instant()).thenReturn(END.minusSeconds(7));
        var rotated = refresh(login).andExpect(status().isOk())
                .andExpect(jsonPath("$.expiresIn").value(7)).andReturn().getResponse();
        checkCookie(rotated, 7);
        var claims = SignedJWT.parse(access(rotated)).getJWTClaimsSet();
        assertThat(claims.getExpirationTime().toInstant()).isEqualTo(END);
        assertThat(db.queryForObject("select expires_at from auth_sessions where id = ?",
                Timestamp.class, sid(login)).toInstant()).isEqualTo(END);
        me(rotated).andExpect(status().isOk());
        when(clock.instant()).thenReturn(END);
        me(rotated).andExpect(status().isUnauthorized());
        mvc.perform(write(REFRESH, login.getCookie(CSRF)).cookie(rotated.getCookie(COOKIE)))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"));
    }

    @Test
    void concurrentReuseWaitsOnUserThenCommitsOneRotationAndRevocation() throws Exception {
        var login = signIn(true);
        var sid = sid(login);
        var id = body(login).at("/user/id").asLong();
        var barrier = new CyclicBarrier(2);
        Callable<MockHttpServletResponse> attempt = () -> {
            barrier.await(10, TimeUnit.SECONDS);
            return refresh(login).andReturn().getResponse();
        };
        try (var pool = Executors.newFixedThreadPool(2)) {
            var attempts = tx.execute(status -> {
                int blocker = db.queryForObject("select pg_backend_pid() from users where id = ? for update",
                        Integer.class, id);
                var submitted = List.of(pool.submit(attempt), pool.submit(attempt));
                // The second waiter can queue behind the first on the same tuple.
                await().atMost(10, TimeUnit.SECONDS).until(() -> db.queryForObject("""
                        with recursive blocked(pid) as (
                            select ?::int
                            union
                            select a.pid from pg_stat_activity a join blocked b on b.pid = any(pg_blocking_pids(a.pid))
                        )
                        select count(*) from pg_stat_activity join blocked using(pid)
                        where pid <> ? and query ilike '%users%for%update%'
                        """, Integer.class, blocker, blocker) == 2);
                // Neither request may have taken the session lock first.
                db.queryForObject("select id from auth_sessions where id = ? for update nowait", UUID.class, sid);
                return submitted;
            });
            var one = attempts.get(0).get(10, TimeUnit.SECONDS);
            var two = attempts.get(1).get(10, TimeUnit.SECONDS);
            assertThat(List.of(one.getStatus(), two.getStatus())).containsExactlyInAnyOrder(200, 401);
            var rejected = one.getStatus() == 401 ? one : two;
            assertThat(body(rejected).get("code").asText()).isEqualTo("INVALID_REFRESH_TOKEN");
            assertThat(rejected.getCookie(COOKIE) == null).isTrue();
        }
        var observer = new JdbcTemplate(dataSource(db.queryForObject("select current_schema()", String.class)));
        assertThat(observer.queryForObject("""
                select revoked_at is not null and
                    (select count(*) from auth_refresh_history where session_id = s.id) = 1
                from auth_sessions s where id = ?
                """, Boolean.class, sid)).isTrue();
        me(login).andExpect(status().isUnauthorized());
    }
}
