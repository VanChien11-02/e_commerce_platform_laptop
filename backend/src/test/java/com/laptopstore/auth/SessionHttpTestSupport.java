package com.laptopstore.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.laptopstore.IntegrationDatabase;
import com.nimbusds.jwt.SignedJWT;
import jakarta.servlet.http.Cookie;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@ActiveProfiles("it")
abstract class SessionHttpTestSupport extends IntegrationDatabase {
    static final String REFRESH = "/api/v1/auth/refresh";
    static final String LOGOUT = "/api/v1/auth/logout";
    static final String COOKIE = "REFRESH_TOKEN";
    static final String CSRF = "XSRF-TOKEN";
    static final String HEADER = "X-XSRF-TOKEN";
    static final Instant START = Instant.parse("2026-12-25T00:00:00Z");
    static final Instant END = Instant.parse("2027-01-01T00:00:00Z");

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;
    @MockitoBean Clock clock;

    private final String email = UUID.randomUUID() + "@example.org";
    private final String password = UUID.randomUUID().toString();

    @BeforeEach
    void startClock() {
        when(clock.instant()).thenReturn(START);
    }

    MockHttpServletResponse signIn(boolean register) throws Exception {
        var initial = mvc.perform(get("/api/v1/health")).andReturn().getResponse().getCookie(CSRF);
        String body = "\"email\":\"" + email + "\",\"password\":\"" + password + "\"";
        if (register) body += ",\"fullName\":\"An\",\"phone\":\"012345678\"";
        var response = mvc.perform(post(register ? "/api/v1/auth/register" : "/api/v1/auth/login")
                        .secure(true).cookie(initial).header(HEADER, initial.getValue())
                        .contentType("application/json").content("{" + body + "}"))
                .andExpect(status().is(register ? 201 : 200))
                .andExpect(cookie().exists(COOKIE)).andReturn().getResponse();
        checkCookie(response, 604800);
        return response;
    }

    void checkCookie(MockHttpServletResponse response, int seconds) {
        var cookie = response.getCookie(COOKIE);
        assertThat(cookie.getPath()).isEqualTo("/api/v1/auth");
        assertThat(cookie.isHttpOnly()).isTrue();
        assertThat(cookie.getSecure()).isTrue();
        assertThat(cookie.getAttribute("SameSite")).isEqualTo("Strict");
        assertThat(cookie.getMaxAge()).isEqualTo(seconds);
        assertThat(response.getHeader("Cache-Control")).contains("no-store");
    }

    MockHttpServletRequestBuilder write(String path, Cookie csrf) {
        return post(path).secure(true).cookie(csrf).header(HEADER, csrf.getValue());
    }

    ResultActions refresh(MockHttpServletResponse login) throws Exception {
        return mvc.perform(write(REFRESH, login.getCookie(CSRF)).cookie(login.getCookie(COOKIE)));
    }

    JsonNode body(MockHttpServletResponse response) throws Exception {
        return json.readTree(response.getContentAsByteArray());
    }

    String access(MockHttpServletResponse response) throws Exception {
        return body(response).get("accessToken").asText();
    }

    UUID sid(MockHttpServletResponse response) throws Exception {
        return UUID.fromString(SignedJWT.parse(access(response)).getJWTClaimsSet().getStringClaim("sid"));
    }

    ResultActions me(MockHttpServletResponse response) throws Exception {
        return mvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + access(response)));
    }
}
