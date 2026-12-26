package com.laptopstore.auth;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class PasswordChangeConcurrencyIT extends SessionHttpTestSupport {
    @Autowired TransactionTemplate tx;
    @Autowired PasswordEncoder encoder;

    private final String next = "ệ".repeat(23) + "a b";

    private ResultActions change(MockHttpServletResponse login, String current) throws Exception {
        return mvc.perform(update(PASSWORD, login, Map.of("currentPassword", current, "newPassword", next)));
    }

    private ResultActions oldLogin(MockHttpServletResponse login) throws Exception {
        return mvc.perform(write("/api/v1/auth/login", login.getCookie(CSRF)).contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("email", email, "password", password))));
    }

    private String hash() {
        return db.queryForObject("select password_hash from users where email = ?", String.class, email);
    }

    @ParameterizedTest
    @ValueSource(strings = {"CUSTOMER", "ADMIN"})
    void successRequiresFreshCredentialsOnAllOwnDevicesOnly(String role) throws Exception {
        var first = signIn(true);
        db.update("update users set role = ? where email = ?", role, email);
        var caller = signIn(false);
        var other = registerOtherUser();
        var response = change(caller, "\uFEFF" + password + "\u00a0").andExpect(status().isNoContent())
                .andExpect(content().string("")).andReturn().getResponse();
        checkCookie(response, 0);
        assertThat(response.getCookie(COOKIE).getValue().isEmpty()).isTrue();
        assertThat(response.getCookie(CSRF).getValue().equals(caller.getCookie(CSRF).getValue())).isFalse();
        assertThat(encoder.matches(next, hash())).isTrue();
        for (var device : List.of(first, caller)) {
            me(device).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("SESSION_REVOKED"));
            refresh(device).andExpect(status().isUnauthorized());
        }
        me(other).andExpect(status().isOk());
        refresh(other).andExpect(status().isOk());
        oldLogin(caller).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
        var fresh = signIn(false, email, " " + next + " ");
        me(fresh).andExpect(status().isOk()).andExpect(jsonPath("$.role").value(role));
        // The first 72 bytes match exactly. A truncated comparison would incorrectly accept this input.
        change(fresh, next + "x").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("WRONG_PASSWORD"));
        me(fresh).andExpect(status().isOk());
    }

    @Test
    void repeatedPasswordKeepsHashCookiesAndAllSessionsAndWrongCurrentTakesPriority() throws Exception {
        var caller = signIn(true);
        var other = signIn(false);
        var original = hash();
        mvc.perform(update(PASSWORD, caller, Map.of("currentPassword", "wrong", "newPassword", password)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("WRONG_PASSWORD"))
                .andExpect(jsonPath("$.fieldErrors.currentPassword").isNotEmpty())
                .andExpect(jsonPath("$.fieldErrors.newPassword").doesNotExist());
        for (String repeated : List.of(password, "\uFEFF " + password + "\u00a0")) {
            var result = mvc.perform(update(PASSWORD, caller, Map.of("currentPassword", password, "newPassword", repeated)))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PASSWORD_SAME_AS_CURRENT"))
                    .andExpect(jsonPath("$.fieldErrors.newPassword").isNotEmpty())
                    .andExpect(cookie().doesNotExist(COOKIE)).andExpect(cookie().doesNotExist(CSRF))
                    .andReturn().getResponse();
            assertThat(body(result).toString()).doesNotContain(password, original);
        }
        assertThat(hash().equals(original)).isTrue();
        for (var device : List.of(caller, other)) {
            me(device).andExpect(status().isOk());
            refresh(device).andExpect(status().isOk());
        }
    }

    @Test
    void wrongOrOverlongCurrentPasswordNeverChangesCredentialsOrSessions() throws Exception {
        var first = signIn(true);
        var second = signIn(false);
        var original = hash();
        for (String wrong : List.of("wrong", password + " x", password + "x".repeat(40))) {
            var result = change(first, wrong).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("WRONG_PASSWORD"))
                    .andExpect(cookie().doesNotExist(COOKIE)).andExpect(cookie().doesNotExist(CSRF))
                    .andReturn().getResponse();
            var error = body(result).toString();
            assertThat(error.contains(wrong) || error.contains(next) || error.contains(original)).isFalse();
        }
        assertThat(hash().equals(original)).isTrue();
        refresh(first).andExpect(status().isOk());
        refresh(second).andExpect(status().isOk());
    }

    @Test
    void legacyLoginCanChangeToExactlyEightTrimmedCodePoints() throws Exception {
        signIn(true);
        var legacy = " " + password.substring(0, 5) + " ";
        var oldEncoder = new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder();
        db.update("update users set password_hash = ? where email = ?", oldEncoder.encode(legacy), email);
        var login = signIn(false, email, legacy);
        change(login, legacy.trim()).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("WRONG_PASSWORD"));
        var replacement = " " + password.substring(0, 5) + "  😀 ";
        mvc.perform(update(PASSWORD, login, Map.of("currentPassword", legacy, "newPassword", replacement)))
                .andExpect(status().isNoContent());
        me(signIn(false, email, replacement.trim())).andExpect(status().isOk());
    }

    @Test
    void invalidPasswordsAndExtraFieldsNeverRevokeSessions() throws Exception {
        var login = signIn(true);
        var original = hash();
        for (String invalid : List.of(" 123456😀 ", "ệ".repeat(24) + "x", "x".repeat(73))) {
            var result = mvc.perform(update(PASSWORD, login, Map.of("currentPassword", password, "newPassword", invalid)))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                    .andExpect(jsonPath("$.fieldErrors.newPassword").exists()).andReturn().getResponse();
            var error = body(result).toString();
            assertThat(error.contains(password) || error.contains(invalid)).isFalse();
        }
        for (var payload : List.of(Map.of("newPassword", next), Map.of("currentPassword", password),
                Map.of("currentPassword", password, "newPassword", 123456789012L),
                Map.of("currentPassword", password, "newPassword", next, "userId", 42),
                Map.of("currentPassword", password, "newPassword", next, "confirmPassword", next))) {
            mvc.perform(update(PASSWORD, login, payload)).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
        assertThat(hash().equals(original)).isTrue();
        refresh(login).andExpect(status().isOk());
    }

    @Test
    void sessionWriteFailureAtCommitRollsBackPasswordAndEveryRevocation() throws Exception {
        var first = signIn(true);
        var second = signIn(false);
        var original = hash();
        db.execute("""
                create function reject_revocation() returns trigger language plpgsql as $$
                begin raise exception 'forced rollback' using errcode = 'P0601'; end $$
                """);
        try {
            db.execute("""
                    create constraint trigger fail_revocation after update on auth_sessions
                    deferrable initially deferred for each row
                    when (new.id = '%s' and new.revoked_at is not null)
                    execute function reject_revocation()
                    """.formatted(sid(first)));
            var result = change(first, password).andExpect(status().isInternalServerError())
                    .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                    .andExpect(cookie().doesNotExist(COOKIE)).andExpect(cookie().doesNotExist(CSRF))
                    .andReturn();
            assertThat(body(result.getResponse()).toString()).doesNotContain("forced rollback", "P0601", original);
            var cause = NestedExceptionUtils.getMostSpecificCause(result.getResolvedException());
            assertThat(cause).isInstanceOf(SQLException.class);
            assertThat(((SQLException) cause).getSQLState()).isEqualTo("P0601");
        } finally {
            db.execute("drop trigger if exists fail_revocation on auth_sessions");
            db.execute("drop function reject_revocation()");
        }
        assertThat(hash().equals(original)).isTrue();
        me(first).andExpect(status().isOk());
        me(second).andExpect(status().isOk());
        refresh(first).andExpect(status().isOk());
        refresh(second).andExpect(status().isOk());
        oldLogin(first).andExpect(status().isOk());
    }

    @Test
    void loginAndRefreshQueuedBehindTheChangeCannotIssueASession() throws Exception {
        var login = signIn(true);
        var sid = sid(login);
        try (var pool = Executors.newFixedThreadPool(3)) {
            var results = tx.execute(status -> {
                // Hold the session row until the change owns the user lock and both contenders queue behind it.
                int blocker = db.queryForObject("select pg_backend_pid() from auth_sessions where id = ? for update",
                        Integer.class, sid);
                var change = pool.submit(() -> change(login, password).andReturn().getResponse());
                await().atMost(15, TimeUnit.SECONDS).until(() -> db.queryForObject("""
                        select count(*) from pg_stat_activity
                        where ? = any(pg_blocking_pids(pid)) and query ilike '%update auth_sessions%'
                        """, Integer.class, blocker) == 1);
                var signIn = pool.submit(() -> oldLogin(login).andReturn().getResponse());
                var rotate = pool.submit(() -> refresh(login).andReturn().getResponse());
                await().atMost(15, TimeUnit.SECONDS).until(() -> db.queryForObject("""
                        with recursive blocked(pid) as (
                            select ?::int union
                            select a.pid from pg_stat_activity a join blocked b on b.pid = any(pg_blocking_pids(a.pid))
                        )
                        select count(*) from pg_stat_activity join blocked using(pid)
                        where pid <> ? and query ilike '%users%for%update%'
                        """, Integer.class, blocker, blocker) == 2);
                return List.of(change, signIn, rotate);
            });
            assertThat(results.get(0).get(15, TimeUnit.SECONDS).getStatus()).isEqualTo(204);
            var rejectedLogin = results.get(1).get(15, TimeUnit.SECONDS);
            var rejectedRefresh = results.get(2).get(15, TimeUnit.SECONDS);
            assertThat(rejectedLogin.getStatus()).isEqualTo(401);
            assertThat(body(rejectedLogin).path("code").asText()).isEqualTo("INVALID_CREDENTIALS");
            assertThat(rejectedRefresh.getStatus()).isEqualTo(401);
            assertThat(body(rejectedRefresh).path("code").asText()).isEqualTo("INVALID_REFRESH_TOKEN");
        }
        assertThat(db.queryForObject("select count(*) from auth_sessions where user_id = ? and revoked_at is null",
                Integer.class, body(login).at("/user/id").asLong())).isZero();
        me(login).andExpect(status().isUnauthorized());
    }
}
