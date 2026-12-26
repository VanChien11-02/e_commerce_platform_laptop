package com.laptopstore.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.laptopstore.IntegrationDatabase;
import com.laptopstore.auth.repository.AuthSessionRepository;
import com.laptopstore.user.api.UserAccountApi;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@ActiveProfiles("it")
class AuthFlowIT extends IntegrationDatabase {
    private static final String PASSWORD = UUID.randomUUID().toString();
    private static final String REGISTER = "/api/v1/auth/register";
    private static final String LOGIN = "/api/v1/auth/login";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;
    @Autowired UserAccountApi users;
    @Autowired AuthSessionRepository sessions;
    @Autowired TransactionTemplate tx;
    @Autowired PasswordEncoder passwords;

    @Test
    void noDemoAccountsWithoutDemoProfile() {
        assertThat(db.queryForObject("select count(*) from users where email like '%@example.test'", Integer.class))
                .isZero();
    }

    @Test
    void registrationAndLoginCreateSeparateSessionsForTheSameProfile() throws Exception {
        var first = success(send(REGISTER, registration("first@example.org")).andExpect(status().isCreated()));
        var second = success(send(LOGIN, login(" FIRST@example.org ", PASSWORD)).andExpect(status().isOk()));
        assertThat(first.get("user")).isEqualTo(second.get("user"));
        var id = first.at("/user/id").asLong();
        assertThat(id).isPositive();
        assertThat(sessions.findByUserId(id)).hasSize(2)
                .extracting(s -> s.getRefreshTokenHash()).doesNotHaveDuplicates()
                .allMatch(hash -> hash.matches("[a-f0-9]{64}"));
        for (var response : new JsonNode[]{first, second}) {
            var me = mvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + response.get("accessToken").asText()))
                    .andExpect(status().isOk()).andReturn().getResponse();
            assertThat(json.readTree(me.getContentAsByteArray())).isEqualTo(first.get("user"));
        }
        send(REGISTER, registration("FIRST@example.org")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_EXISTS"));
    }

    @Test
    void healthIssuesRealCsrfAndBothPublicPostsRequireTheHeader() throws Exception {
        var cookie = mvc.perform(get("/api/v1/health")).andExpect(status().isOk())
                .andExpect(cookie().exists("XSRF-TOKEN")).andReturn().getResponse().getCookie("XSRF-TOKEN");
        for (String path : new String[]{LOGIN, REGISTER}) {
            mvc.perform(post(path).cookie(cookie).contentType("application/json").content("{}"))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        }
        var rotated = mvc.perform(post(REGISTER).cookie(cookie).header("X-XSRF-TOKEN", cookie.getValue())
                        .contentType("application/json").content(registration("csrf@example.org")))
                .andExpect(status().isCreated()).andReturn().getResponse().getCookie("XSRF-TOKEN");
        assertThat(rotated.getValue()).isNotBlank().isNotEqualTo(cookie.getValue());
        mvc.perform(post(LOGIN).cookie(rotated).header("X-XSRF-TOKEN", rotated.getValue())
                        .contentType("application/json").content(login("csrf@example.org", PASSWORD)))
                .andExpect(status().isOk()).andExpect(cookie().exists("XSRF-TOKEN"));
    }

    @Test
    void bearerMePreservesRotatedCookieForNextLogin() throws Exception {
        String email = "spa@example.org";
        users.createCustomer(email, PASSWORD, "An", "012345678", null);
        var initial = mvc.perform(get("/api/v1/health")).andReturn().getResponse().getCookie("XSRF-TOKEN");
        var login = mvc.perform(post(LOGIN).cookie(initial).header("X-XSRF-TOKEN", initial.getValue())
                        .contentType("application/json").content(login(email, PASSWORD)))
                .andExpect(status().isOk()).andReturn().getResponse();
        var rotated = login.getCookie("XSRF-TOKEN");
        assertThat(rotated.getValue()).isNotBlank().isNotEqualTo(initial.getValue());
        var token = json.readTree(login.getContentAsByteArray()).get("accessToken").asText();
        mvc.perform(get("/api/v1/users/me").cookie(rotated).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andExpect(cookie().doesNotExist("XSRF-TOKEN"));
        mvc.perform(post(LOGIN).cookie(rotated).header("X-XSRF-TOKEN", rotated.getValue())
                        .contentType("application/json").content(login(email, PASSWORD)))
                .andExpect(status().isOk()).andExpect(cookie().exists("XSRF-TOKEN"));
    }

    @Test
    void anonymousSpringLogoutIsNotAPublicRedirect() throws Exception {
        send("/logout", "{}").andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                .andExpect(header().doesNotExist("Location"));
    }

    @Test
    void invalidCredentialsAreIndistinguishableAndNeverStartASession() throws Exception {
        var email = "disabled@example.org";
        var profile = users.createCustomer(email, PASSWORD, "An", "012345678", null);
        rejectLogin("missing@example.org", PASSWORD);
        rejectLogin(email, PASSWORD + "x");
        rejectLogin(email, "ệ".repeat(25));
        db.update("update users set deleted_at = now() where id = ?", profile.id());
        rejectLogin(email, PASSWORD);
        assertThat(sessions.findByUserId(profile.id())).isEmpty();
    }

    @Test
    void invalidRequestsCannotSetPrivilegesOrLeakInput() throws Exception {
        for (String property : new String[]{"role", "deletedAt", "id"}) {
            send(REGISTER, registration("tamper@example.org").replace("}", ",\"" + property + "\":\"ADMIN\"}"))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
        send(REGISTER, "{}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors.phone").exists());
        send(LOGIN, "{").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("MALFORMED_JSON"));
        assertThat(db.queryForObject("select count(*) from users where email = 'tamper@example.org'", Integer.class)).isZero();
    }

    @Test
    void failedSessionInsertRollsBackCustomer() throws Exception {
        db.execute("alter table auth_sessions add constraint reject_session check (false) not valid");
        try {
            send(REGISTER, registration("rollback@example.org"))
                    .andExpect(status().isInternalServerError())
                    .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                    .andExpect(jsonPath("$.message").value("Hệ thống đang gặp sự cố. Vui lòng thử lại sau."));
            assertThat(db.queryForObject("select count(*) from users where email = 'rollback@example.org'", Integer.class)).isZero();
        } finally {
            db.execute("alter table auth_sessions drop constraint reject_session");
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void loginRechecksVerifiedHashAndEnabledFlagAfterWaitingForUserLock(boolean reset) throws Exception {
        var email = UUID.randomUUID() + "@example.org";
        var id = users.createCustomer(email, PASSWORD, "An", "012345678", null).id();
        try (var pool = Executors.newSingleThreadExecutor()) {
            var attempt = tx.execute(status -> {
                // Even re-encoding the same password changes the verified version.
                if (reset) db.update("update users set password_hash = ? where id = ?", passwords.encode(PASSWORD), id);
                else db.update("update users set deleted_at = now() where id = ?", id);
                int pid = db.queryForObject("select pg_backend_pid()", Integer.class);
                var result = pool.submit(() -> send(LOGIN, login(email, PASSWORD)));
                await().atMost(10, TimeUnit.SECONDS).until(() -> db.queryForObject("""
                        select exists(select 1 from pg_stat_activity
                          where ? = any(pg_blocking_pids(pid)))
                        """, Boolean.class, pid));
                return result;
            });
            attempt.get(10, TimeUnit.SECONDS).andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
        }
        assertThat(sessions.findByUserId(id)).isEmpty();
    }

    private void rejectLogin(String email, String password) throws Exception {
        send(LOGIN, login(email, password)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }

    private String registration(String email) {
        return login(email, PASSWORD).replace("}", ",\"fullName\":\"An\",\"phone\":\"012345678\"}");
    }

    private String login(String email, String password) {
        return "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}";
    }

    private ResultActions send(String path, String body) throws Exception {
        var cookie = mvc.perform(get("/api/v1/health")).andReturn().getResponse().getCookie("XSRF-TOKEN");
        return mvc.perform(post(path).cookie(cookie).header("X-XSRF-TOKEN", cookie.getValue())
                .contentType("application/json").content(body));
    }

    private JsonNode success(ResultActions result) throws Exception {
        var response = result.andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(jsonPath("$.tokenType").value("Bearer")).andExpect(jsonPath("$.expiresIn").value(900))
                .andExpect(jsonPath("$.user.role").value("CUSTOMER")).andReturn().getResponse();
        var body = json.readTree(response.getContentAsByteArray());
        assertThat(body.fieldNames()).toIterable().containsOnly("user", "accessToken", "tokenType", "expiresIn");
        assertThat(body.get("user").fieldNames()).toIterable().containsOnly(
                "id", "email", "phone", "address", "role", "fullName", "createdAt");
        return body;
    }
}
