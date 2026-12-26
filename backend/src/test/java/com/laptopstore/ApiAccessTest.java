package com.laptopstore;

import com.laptopstore.common.HealthController;
import com.laptopstore.config.SecurityConfig;
import com.laptopstore.auth.api.SessionValidationApi;
import com.laptopstore.common.HealthController;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(HealthController.class)
@Import(SecurityConfig.class)
class ApiAccessTest {
    @MockitoBean JwtDecoder decoder;
    @MockitoBean SessionValidationApi sessions;
    @Autowired MockMvc mvc;

    @Test
    void anonymousClientCanCheckApi() throws Exception {
        mvc.perform(get("/api/v1/health"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void anonymousClientCannotReadAdminData() throws Exception {
        mvc.perform(get("/api/v1/admin/orders")).andExpect(status().isUnauthorized());
    }
}
