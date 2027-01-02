package com.laptopstore.newsletter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.laptopstore.IntegrationDatabase;
import com.laptopstore.user.service.UserAccountService;
import jakarta.servlet.http.Cookie;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
class NewsletterAndSystemIntegrationsIT extends IntegrationDatabase {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;
    @Autowired UserAccountService accounts;
    @Autowired PasswordEncoder passwords;

    @Test
    void guestSubscribesIdempotentlyAndAdminReadsSubscribersAndIntegrations() throws Exception {
        var csrfRes = mvc.perform(get("/api/v1/health")).andExpect(status().isOk()).andReturn();
        Cookie xsrf = csrfRes.getResponse().getCookie("XSRF-TOKEN");
        assertThat(xsrf).isNotNull();

        // 1. Guest subscribes with mixed-case email -> 201 Created
        mvc.perform(post("/api/v1/newsletter/subscriptions")
                .cookie(xsrf)
                .header("X-XSRF-TOKEN", xsrf.getValue())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"  Khach.Demo@Example.Test  \"}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.email").value("khach.demo@example.test"))
            .andExpect(jsonPath("$.alreadySubscribed").value(false));

        // 2. Duplicate subscribe -> 200 OK idempotent
        mvc.perform(post("/api/v1/newsletter/subscriptions")
                .cookie(xsrf)
                .header("X-XSRF-TOKEN", xsrf.getValue())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"khach.demo@example.test\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.alreadySubscribed").value(true));

        // 3. Invalid email -> 400
        mvc.perform(post("/api/v1/newsletter/subscriptions")
                .cookie(xsrf)
                .header("X-XSRF-TOKEN", xsrf.getValue())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"not-an-email\"}"))
            .andExpect(status().isBadRequest());

        // 4. Customer blocked on admin newsletter & integrations
        accounts.createCustomer("cust-news@example.test", "CustPass123", "Khách", "0901111222", null);
        String custToken = loginAndGetToken("cust-news@example.test", "CustPass123");
        mvc.perform(get("/api/v1/admin/newsletter/subscriptions").header("Authorization", "Bearer " + custToken))
            .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/admin/system/integrations").header("Authorization", "Bearer " + custToken))
            .andExpect(status().isForbidden());

        // 5. Admin reads newsletter subscribers and system integrations (no secrets leaked)
        db.update(
            "INSERT INTO users(email, password_hash, full_name, role) VALUES (?, ?, ?, 'ADMIN')",
            "admin-news@example.test",
            passwords.encode("AdminPass123"),
            "Quản trị"
        );
        String adminToken = loginAndGetToken("admin-news@example.test", "AdminPass123");
        mvc.perform(get("/api/v1/admin/newsletter/subscriptions").header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].email").value("khach.demo@example.test"));

        var intRes = mvc.perform(get("/api/v1/admin/system/integrations").header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.delivery.provider").isNotEmpty())
            .andExpect(jsonPath("$.mail.host").isNotEmpty())
            .andExpect(jsonPath("$.payment.bankName").isNotEmpty())
            .andExpect(jsonPath("$.ai.model").isNotEmpty())
            .andExpect(jsonPath("$.ai.enabled").isBoolean())
            .andExpect(jsonPath("$.ai.geminiConfigured").isBoolean())
            .andExpect(jsonPath("$.ai.zaloConfigured").isBoolean())
            .andReturn();
        assertThat(intRes.getResponse().getContentAsString()).doesNotContain("password", "apiKey", "secretKey");
    }

    private String loginAndGetToken(String email, String password) throws Exception {
        var health = mvc.perform(get("/api/v1/health")).andReturn();
        Cookie xsrf = health.getResponse().getCookie("XSRF-TOKEN");
        var res = mvc.perform(post("/api/v1/auth/login")
                .cookie(xsrf)
                .header("X-XSRF-TOKEN", xsrf.getValue())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", email, "password", password))))
            .andExpect(status().isOk())
            .andReturn();
        return json.readTree(res.getResponse().getContentAsString()).get("accessToken").asText();
    }
}
