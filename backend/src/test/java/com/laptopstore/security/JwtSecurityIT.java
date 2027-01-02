package com.laptopstore.security;

import com.laptopstore.IntegrationDatabase;
import com.laptopstore.auth.repository.AuthSessionRepository;
import com.laptopstore.auth.entity.AuthSession;
import com.laptopstore.user.api.UserAccountApi;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"JWT_ISSUER=unexpected-issuer", "JWT_AUDIENCE=unexpected-audience"})
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@ActiveProfiles("it")
@Import(JwtSecurityIT.Probe.class)
class JwtSecurityIT extends IntegrationDatabase {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired UserAccountApi users;
    @Autowired TransactionTemplate tx;
    @Autowired KeyPair keys;
    @MockitoSpyBean AuthSessionRepository sessions;
    private Long id;
    private UUID sid;
    private Instant now;

    @RestController
    static class Probe {
        @GetMapping("/api/v1/admin/probe")
        String admin() { return "admin"; }

        @PostMapping("/api/v1/checkout/probe")
        String checkout() { return "checkout"; }
    }

    @BeforeEach
    void setup() {
        now = Instant.now();
        id = users.createCustomer(UUID.randomUUID() + "@example.org", UUID.randomUUID().toString(),
                "An", "012345678", null).id();
        sid = tx.execute(status -> sessions.save(new AuthSession(id, UUID.randomUUID().toString(), now)).getId());
    }

    @Test
    void badSignatureAlgorithmAndMalformedClaimsNeverReadSessions() throws Exception {
        clearInvocations(sessions);
        reject(sign(claims(), KeyPairGenerator.getInstance("RSA").generateKeyPair(), JWSAlgorithm.RS256), "INVALID_TOKEN");
        reject(sign(claims(), keys, JWSAlgorithm.RS512), "INVALID_TOKEN");
        for (String name : new String[]{"iss", "aud", "iat", "exp", "sid", "sub"}) {
            reject(sign(claims().claim(name, null)), "INVALID_TOKEN");
        }
        reject(sign(claims().issuer("other")), "INVALID_TOKEN");
        reject(sign(claims().audience("other")), "INVALID_TOKEN");
        reject(sign(claims().claim("sid", "1-2-3-4-5")), "INVALID_TOKEN");
        reject(sign(claims().subject("0")), "INVALID_TOKEN");
        reject(sign(claims().subject("abc")), "INVALID_TOKEN");
        reject(sign(claims().subject("9".repeat(20))), "INVALID_TOKEN");
        reject(sign(claims().issueTime(Date.from(now.plusSeconds(60)))), "INVALID_TOKEN");
        reject(sign(claims().issueTime(Date.from(now.minusSeconds(120)))
                .expirationTime(Date.from(now.minusSeconds(1)))), "TOKEN_EXPIRED");
        verifyNoInteractions(sessions);
    }

    @Test
    void tokenRequiresMatchingActiveAccountAndUnexpiredUnrevokedSession() throws Exception {
        var token = sign(claims());
        var other = users.createCustomer("other@example.org", UUID.randomUUID().toString(), "B", "012345678", null);
        reject(sign(claims().subject(other.id().toString())), "SESSION_REVOKED");
        db.update("update users set deleted_at = now() where id = ?", id);
        reject(token, "SESSION_REVOKED");
        db.update("update users set deleted_at = null where id = ?", id);
        mvc.perform(get("/api/v1/users/me").header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id));
        db.update("update auth_sessions set revoked_at = now() where id = ?", sid);
        reject(token, "SESSION_REVOKED");
        // Use the application's clock with a clear margin; PostgreSQL now() is a different clock.
        db.update("""
                update auth_sessions set revoked_at = null, created_at = now() - interval '1 day',
                    expires_at = ? where id = ?
                """, java.sql.Timestamp.from(Instant.now().minusSeconds(1)), sid);
        reject(token, "SESSION_REVOKED");
    }

    @Test
    void roleIsReadFromDatabaseOnEachRequestAndBearerCannotBypassCsrf() throws Exception {
        var token = sign(claims().claim("role", "ADMIN"));
        var cookie = mvc.perform(get("/api/v1/health")).andReturn().getResponse().getCookie("XSRF-TOKEN");
        forbidden(mvc.perform(get("/api/v1/admin/probe").header("Authorization", token)), "ACCESS_DENIED");
        forbidden(mvc.perform(post("/api/v1/checkout/probe").cookie(cookie).header("Authorization", token)),
                "CSRF_INVALID");
        mvc.perform(post("/api/v1/checkout/probe").cookie(cookie).header("X-XSRF-TOKEN", cookie.getValue())
                        .header("Authorization", token)).andExpect(status().isOk());
        db.update("update users set role = 'ADMIN' where id = ?", id);
        mvc.perform(get("/api/v1/admin/probe").header("Authorization", token)).andExpect(status().isOk());
        forbidden(mvc.perform(post("/api/v1/checkout/probe").cookie(cookie).header("X-XSRF-TOKEN", cookie.getValue())
                        .header("Authorization", token)), "ACCESS_DENIED");
    }

    private JWTClaimsSet.Builder claims() {
        return new JWTClaimsSet.Builder().issuer("laptop-store").audience("laptop-store-api")
                .issueTime(Date.from(now)).expirationTime(Date.from(now.plusSeconds(900)))
                .subject(id.toString()).claim("sid", sid.toString());
    }

    private String sign(JWTClaimsSet.Builder claims) throws Exception {
        return sign(claims, keys, JWSAlgorithm.RS256);
    }

    private String sign(JWTClaimsSet.Builder claims, KeyPair pair, JWSAlgorithm algorithm) throws Exception {
        var jwt = new SignedJWT(new JWSHeader(algorithm), claims.build());
        jwt.sign(new RSASSASigner(pair.getPrivate()));
        return "Bearer " + jwt.serialize();
    }

    private void reject(String token, String code) throws Exception {
        unauthorized(mvc.perform(get("/api/v1/users/me").header("Authorization", token)), code);
    }

    private void unauthorized(ResultActions result, String code) throws Exception {
        result.andExpect(status().isUnauthorized()).andExpect(header().string("WWW-Authenticate", "Bearer"))
                .andExpect(content().contentTypeCompatibleWith("application/json"))
                .andExpect(jsonPath("$.status").value(401)).andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.message").value("Cần đăng nhập lại."))
                .andExpect(jsonPath("$.fieldErrors").isMap()).andExpect(jsonPath("$.fieldErrors").isEmpty());
    }

    private void forbidden(ResultActions result, String code) throws Exception {
        result.andExpect(status().isForbidden()).andExpect(header().doesNotExist("WWW-Authenticate"))
                .andExpect(content().contentTypeCompatibleWith("application/json"))
                .andExpect(jsonPath("$.status").value(403)).andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.message").value("Yêu cầu bị từ chối."))
                .andExpect(jsonPath("$.fieldErrors").isMap()).andExpect(jsonPath("$.fieldErrors").isEmpty());
    }

    @Test
    void missingTokenIsAnApiError() throws Exception {
        for (String path : new String[]{"/api/v1/users/me", "/api/v1/auth/login", "/api/v1/auth/register"}) {
            unauthorized(mvc.perform(get(path)), "UNAUTHENTICATED");
        }
    }
}
