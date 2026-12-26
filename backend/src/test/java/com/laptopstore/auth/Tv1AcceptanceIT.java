package com.laptopstore.auth;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@TestPropertySource(properties = {"springdoc.api-docs.enabled=true", "app.mail.enabled=false"})
class Tv1AcceptanceIT extends SessionHttpTestSupport {
    private static final String USERS = "/api/v1/admin/users";
    private static final String LOGIN = "/api/v1/auth/login";
    private static final String REGISTER = "/api/v1/auth/register";

    @Test
    void logoutIsLocalButChangingPasswordEndsEverySessionAndKeepsProfile() throws Exception {
        var first = signIn(true);
        var second = signIn(false);
        var rotated = refresh(second).andExpect(status().isOk()).andReturn().getResponse();
        mvc.perform(write(LOGOUT, second.getCookie(CSRF)).cookie(rotated.getCookie(COOKIE)))
                .andExpect(status().isNoContent());
        me(rotated).andExpect(status().isUnauthorized());
        me(first).andExpect(status().isOk());
        var third = signIn(false);
        mvc.perform(update(ME, first, Map.of("fullName", "  Thu An  ", "phone", "012345678")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.fullName").value("Thu An"));
        var next = UUID.randomUUID().toString();
        mvc.perform(update(PASSWORD, first, Map.of("currentPassword", password, "newPassword", next)))
                .andExpect(status().isNoContent());
        for (var old : List.of(first, third)) {
            me(old).andExpect(status().isUnauthorized());
            refresh(old).andExpect(status().isUnauthorized());
        }
        mvc.perform(write(LOGIN, first.getCookie(CSRF)).contentType("application/json")
                        .content(json.writeValueAsBytes(Map.of("email", email, "password", password))))
                .andExpect(status().isUnauthorized());
        me(signIn(false, email, next)).andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Thu An"));
    }

    @Test
    void adminChecksFailClosedAndRestoreOnlyReactivatesTheExistingAccount() throws Exception {
        var customer = signIn(true);
        long id = body(customer).at("/user/id").asLong();
        var path = USERS + "/" + id;
        mvc.perform(get(path).header("Authorization", "Bearer " + access(customer)))
                .andExpect(status().isForbidden());

        var adminEmail = UUID.randomUUID() + "@example.org";
        var adminPassword = UUID.randomUUID().toString();
        signIn(true, adminEmail, adminPassword);
        db.update("update users set role = 'ADMIN' where email = ?", adminEmail);
        var admin = signIn(false, adminEmail, adminPassword);
        var bearer = "Bearer " + access(admin);
        var csrf = admin.getCookie(CSRF);
        mvc.perform(get(USERS).param("q", email).header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].id").value(id));
        mvc.perform(delete(path).header("Authorization", bearer).cookie(csrf).header(HEADER, csrf.getValue()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("ACCOUNT_CHECK_UNAVAILABLE"));
        me(customer).andExpect(status().isOk());

        // Simulate a previously closed account without bypassing checks in the application.
        db.update("update users set deleted_at = now() where id = ?", id);
        db.update("update auth_sessions set revoked_at = created_at where user_id = ?", id);
        mvc.perform(get(path).header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.deletedAt").isString());
        mvc.perform(write(REGISTER, csrf).contentType("application/json").content(json.writeValueAsBytes(
                        Map.of("email", email, "password", password, "fullName", "An", "phone", "012345678"))))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("EMAIL_EXISTS"));
        mvc.perform(write(path + "/restore", csrf).header("Authorization", bearer))
                .andExpect(status().isNoContent());
        me(customer).andExpect(status().isUnauthorized());
        me(signIn(false)).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id));
    }

    @Test
    void disabledMailReturnsServiceUnavailable() throws Exception {
        var csrf = mvc.perform(get("/api/v1/health")).andReturn().getResponse().getCookie(CSRF);
        var requests = Map.of("forgot-password", Map.of("email", email),
                "verify-otp", Map.of("email", email, "otp", "123456"),
                "reset-password", Map.of("newPassword", UUID.randomUUID().toString()));
        for (var request : requests.entrySet()) {
            mvc.perform(write("/api/v1/auth/" + request.getKey(), csrf).contentType("application/json")
                            .content(json.writeValueAsBytes(request.getValue())))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.status").value(503))
                    .andExpect(jsonPath("$.code").value("MAIL_SERVICE_UNAVAILABLE"))
                    .andExpect(jsonPath("$.fieldErrors").isMap()).andExpect(jsonPath("$.fieldErrors").isEmpty());
        }
    }

    @Test
    void openApiDescribesAllFourteenOperationsIncludingCookieAndBearerRequirements() throws Exception {
        var spec = body(mvc.perform(get("/v3/api-docs")).andExpect(status().isOk()).andReturn().getResponse());
        var paths = spec.path("paths");
        contract(paths, REGISTER, "post", "RegisterRequest", "201", "AuthResponse");
        contract(paths, LOGIN, "post", "LoginRequest", "200", "AuthResponse");
        contract(paths, REFRESH, "post", null, "200", "AuthResponse");
        contract(paths, LOGOUT, "post", null, "204", null);
        contract(paths, "/api/v1/auth/forgot-password", "post", "ForgotPasswordRequest", "202", "ResetMessage");
        contract(paths, "/api/v1/auth/verify-otp", "post", "VerifyOtpRequest", "204", null);
        contract(paths, "/api/v1/auth/reset-password", "post", "ResetPasswordRequest", "204", null);
        assertThat(paths.path("/api/v1/auth/reset-password").at("/post/parameters").findValuesAsText("name"))
                .contains("PASSWORD_RESET_TOKEN", "X-Reset-Request");
        contract(paths, ME, "get", null, "200", "UserProfile");
        contract(paths, ME, "put", "UpdateProfileRequest", "200", "UserProfile");
        contract(paths, PASSWORD, "put", "ChangePasswordRequest", "204", null);
        contract(paths, USERS, "get", null, "200", "UserPage");
        contract(paths, USERS + "/{id}", "get", null, "200", "AdminUser");
        contract(paths, USERS + "/{id}", "delete", null, "204", null);
        contract(paths, USERS + "/{id}/restore", "post", null, "204", null);
        assertThat(paths.path(USERS).at("/get/parameters").findValuesAsText("name"))
                .containsExactlyInAnyOrder("q", "status", "page", "size", "sort");
        assertThat(paths.path(USERS + "/{id}").at("/delete/responses/503/content/application~1json/schema/$ref").asText())
                .isEqualTo("#/components/schemas/ApiError");
        assertThat(spec.at("/components/securitySchemes/bearerAuth/scheme").asText()).isEqualTo("bearer");
        assertThat(paths.path(USERS + "/{id}").at("/get/parameters/0/schema/type").asText()).isEqualTo("integer");
    }

    private void contract(JsonNode paths, String path, String method, String input, String status, String output) {
        var op = paths.path(path).path(method);
        var result = op.path("responses").path(status);
        assertThat(result.isMissingNode()).as("%s %s %s", method, path, status).isFalse();
        assertThat(op.has("requestBody")).isEqualTo(input != null);
        if (input != null) {
            assertThat(op.has("responses") && op.path("responses").has("400")).isTrue();
            assertThat(op.at("/requestBody/content/application~1json/schema/$ref").asText())
                    .isEqualTo("#/components/schemas/" + input);
        }
        assertThat(result.has("content")).isEqualTo(output != null);
        if (output != null) {
            assertThat(result.at("/content/application~1json/schema/$ref").asText())
                    .isEqualTo("#/components/schemas/" + output);
        }
        assertThat(op.at("/security/0").has("bearerAuth")).isEqualTo(path.startsWith(ME) || path.startsWith(USERS));
        var params = op.path("parameters").findValuesAsText("name");
        if (!method.equals("get")) assertThat(params).contains(HEADER);
        if (path.equals(REFRESH) || path.equals(LOGOUT)) assertThat(params).contains(COOKIE);
    }
}
