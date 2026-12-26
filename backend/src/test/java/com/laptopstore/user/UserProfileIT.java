package com.laptopstore.user;

import com.laptopstore.auth.SessionHttpTestSupport;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class UserProfileIT extends SessionHttpTestSupport {
    @ParameterizedTest
    @ValueSource(strings = {"email", "fullName", "phone", "address"})
    void rejectsNulWithoutCreatingAnAccountOrPartiallyEditingTheProfile(String field) throws Exception {
        var login = signIn(true);
        var csrf = login.getCookie(CSRF);
        var input = new HashMap<>(Map.of("email", UUID.randomUUID() + "@example.org", "fullName", "An",
                "phone", "098765432", "address", "Huế", "password", password));
        input.put(field, "a\0" + input.get(field));
        var before = db.queryForObject("select count(*) from users", Long.class);
        mvc.perform(post("/api/v1/auth/register")
                        .cookie(csrf).header(HEADER, csrf.getValue()).contentType("application/json")
                        .content(json.writeValueAsBytes(input)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors." + field).exists());
        assertThat(db.queryForObject("select count(*) from users", Long.class)).isEqualTo(before);
        if (!field.equals("email")) {
            input.remove("password");
            input.remove("email");
            mvc.perform(update(ME, login, input)).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors." + field).exists());
            assertThat(body(me(login).andReturn().getResponse())).isEqualTo(body(login).get("user"));
        }
    }

    @Test
    void databaseErrorRetainsConstraintNameButOmitsEmailFromLoggedMessage() throws Exception {
        signIn(true);
        var failure = catchThrowableOfType(DuplicateKeyException.class, () -> db.update(
                "insert into users(email, password_hash, full_name) values (?, 'fixture', 'An')", email));
        var message = failure.getMostSpecificCause().getMessage();
        assertThat(message).contains("users_email_ci");
        assertThat(message.contains(email)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"CUSTOMER", "ADMIN"})
    void editsOnlyTheCurrentProfileAndCanClearTheAddress(String role) throws Exception {
        var login = signIn(true);
        var id = body(login).at("/user/id").asLong();
        db.update("update users set role = ? where id = ?", role, id);
        var other = registerOtherUser();
        var otherProfile = body(other).get("user");
        var changes = Map.of("fullName", "  Nguyễn An  ", "phone", "0".repeat(20), "address", "  Huế ");
        var response = mvc.perform(update(ME, login, changes).param("userId", otherProfile.get("id").asText()))
                .andExpect(status().isOk()).andExpect(cookie().doesNotExist(COOKIE))
                .andExpect(cookie().doesNotExist(CSRF)).andReturn().getResponse();
        var expected = body(login).withObject("/user")
                .put("fullName", "Nguyễn An").put("phone", "0".repeat(20)).put("address", "Huế").put("role", role);
        assertThat(body(response)).isEqualTo(expected);
        assertThat(body(me(login).andReturn().getResponse())).isEqualTo(expected);
        assertThat(body(me(other).andReturn().getResponse())).isEqualTo(otherProfile);

        var clearAddress = new HashMap<>(changes);
        clearAddress.put("address", null);
        mvc.perform(update(ME, login, clearAddress)).andExpect(status().isOk());
        assertThat(body(me(login).andReturn().getResponse()).path("address").isNull()).isTrue();
    }

    @Test
    void preservesTheDeliveryAddressCapturedAtCheckout() throws Exception {
        var login = signIn(true);
        long id = body(login).at("/user/id").asLong();
        db.update("update users set address = 'Hà Nội' where id = ?", id);
        db.update("""
                insert into orders(order_code, user_id, request_key, recipient, phone, shipping_address,
                    payment_method, subtotal) values (?, ?, ?, 'An', '012345678', 'Hà Nội', 'COD', 10000000)
                """, UUID.randomUUID().toString(), id, UUID.randomUUID());
        mvc.perform(update(ME, login, Map.of("fullName", "An", "phone", "012345678", "address", "Huế")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.address").value("Huế"));
        assertThat(db.queryForObject("select shipping_address from orders where user_id = ?", String.class, id))
                .isEqualTo("Hà Nội");
    }

    @Test
    void rejectsExtraFieldsAndInvalidProfileValuesWithoutMutatingEitherAccount() throws Exception {
        var login = signIn(true);
        var other = registerOtherUser();
        var otherId = body(other).at("/user/id").asLong();
        for (String key : List.of("id", "userId", "email", "role", "deletedAt", "passwordHash", "extra")) {
            Object value = switch (key) {
                case "id", "userId" -> otherId;
                case "email" -> "another@example.org";
                default -> "ADMIN";
            };
            mvc.perform(update(ME, login, Map.of("fullName", "B", "phone", "123456789", key, value)))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
        for (String phone : List.of("", "12345678", "1".repeat(21), "+123456789")) {
            mvc.perform(update(ME, login, Map.of("fullName", "   ", "phone", phone)))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                    .andExpect(jsonPath("$.fieldErrors.phone").exists())
                    .andExpect(jsonPath("$.fieldErrors.fullName").exists());
        }
        for (var invalid : List.of(Map.of(), Map.of("fullName", "B", "phone", 123456789),
                Map.of("fullName", true, "phone", "012345678"),
                Map.of("fullName", "B", "phone", "012345678", "address", 0))) {
            mvc.perform(update(ME, login, invalid)).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
        assertThat(body(me(login).andReturn().getResponse())).isEqualTo(body(login).get("user"));
        assertThat(body(me(other).andReturn().getResponse())).isEqualTo(body(other).get("user"));
    }

    @Test
    void bothWritesNeedBearerAndCsrf() throws Exception {
        var login = signIn(true);
        var csrf = login.getCookie(CSRF);
        for (String path : List.of(ME, PASSWORD)) {
            mvc.perform(put(path).cookie(csrf).header(HEADER, csrf.getValue()))
                    .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
            mvc.perform(put(path).header("Authorization", "Bearer " + access(login)))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        }
    }
}
