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
public abstract class SessionHttpTestSupport extends IntegrationDatabase {
    static final String REFRESH = "/api/v1/auth/refresh";
    static final String LOGOUT = "/api/v1/auth/logout";
    protected static final String COOKIE = "REFRESH_TOKEN";
    protected static final String CSRF = "XSRF-TOKEN";
    protected static final String HEADER = "X-XSRF-TOKEN";
    protected static final String ME = "/api/v1/users/me";
    protected static final String PASSWORD = ME + "/password";
    static final Instant START = Instant.parse("2026-12-25T00:00:00Z");
    static final Instant END = Instant.parse("2027-01-01T00:00:00Z");

    @Autowired protected MockMvc mvc;
    @Autowired protected ObjectMapper json;
    @Autowired protected JdbcTemplate db;
    @MockitoBean protected Clock clock;

    protected final String email = UUID.randomUUID() + "@example.org";
    protected final String password = UUID.randomUUID().toString();

    @BeforeEach
    void startClock() {
        when(clock.instant()).thenReturn(START);
    }

    protected MockHttpServletResponse signIn(boolean register) throws Exception {
        return signIn(register, email, password);
    }

    protected MockHttpServletResponse registerOtherUser() throws Exception {
        return signIn(true, UUID.randomUUID() + "@example.org", UUID.randomUUID().toString());
    }

    MockHttpServletResponse signIn(boolean register, String email, String password) throws Exception {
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

    protected ResultActions refresh(MockHttpServletResponse login) throws Exception {
        return mvc.perform(write(REFRESH, login.getCookie(CSRF)).cookie(login.getCookie(COOKIE)));
    }

    protected JsonNode body(MockHttpServletResponse response) throws Exception {
        return json.readTree(response.getContentAsByteArray());
    }

    protected String access(MockHttpServletResponse response) throws Exception {
        return body(response).get("accessToken").asText();
    }

    UUID sid(MockHttpServletResponse response) throws Exception {
        return UUID.fromString(SignedJWT.parse(access(response)).getJWTClaimsSet().getStringClaim("sid"));
    }

    protected ResultActions me(MockHttpServletResponse response) throws Exception {
        return mvc.perform(get(ME).header("Authorization", "Bearer " + access(response)));
    }

    protected MockHttpServletRequestBuilder update(String path, MockHttpServletResponse login, Object data)
            throws Exception {
        var csrf = login.getCookie(CSRF);
        return put(path).secure(true).cookie(csrf).header(HEADER, csrf.getValue())
                .header("Authorization", "Bearer " + access(login))
                .contentType("application/json").content(json.writeValueAsBytes(data));
    }
}
