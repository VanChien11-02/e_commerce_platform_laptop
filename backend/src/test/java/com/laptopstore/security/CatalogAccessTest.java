package com.laptopstore.security;

import com.laptopstore.auth.api.SessionValidationApi;
import com.laptopstore.config.SecurityConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest
@ContextConfiguration(classes = {SecurityConfig.class, CatalogAccessTest.Routes.class})
class CatalogAccessTest {
    @MockitoBean JwtDecoder decoder;
    @MockitoBean SessionValidationApi sessions;
    @Autowired MockMvc mvc;

    @TestComponent
    @RestController
    static class Routes {
        @GetMapping({
                "/api/v1/products",
                "/api/v1/products/{slug}",
                "/api/v1/products/{productId}/reviews",
                "/api/v1/products/{productId}/reviews/summary",
                "/api/v1/catalog/metadata"
        })
        String catalog() { return "catalog"; }

        @PostMapping("/api/v1/admin/inventory/imports")
        String importStock() { return "imported"; }
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/api/v1/products?page=1",
            "/api/v1/products/laptop-15",
            "/api/v1/products/42/reviews",
            "/api/v1/products/42/reviews/summary",
            "/api/v1/catalog/metadata"
    })
    void anonymousVisitorsCanBrowseCatalog(String path) throws Exception {
        mvc.perform(get(path)).andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/v1/products/42/other", "/api/v1/catalog/other"})
    void otherCatalogReadsStillRequireLogin(String path) throws Exception {
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/api/v1/products",
            "/api/v1/products/laptop-15",
            "/api/v1/products/42/reviews",
            "/api/v1/products/42/reviews/summary",
            "/api/v1/catalog/metadata"
    })
    void publicReadAccessDoesNotAllowAnonymousWrites(String path) throws Exception {
        mvc.perform(post(path).with(csrf())).andExpect(status().isUnauthorized());
    }

    @Test
    void customerCannotImportStock() throws Exception {
        mvc.perform(post("/api/v1/admin/inventory/imports").with(user("buyer").roles("CUSTOMER")).with(csrf()))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    @Test
    void adminCanImportStockWithCsrf() throws Exception {
        mvc.perform(post("/api/v1/admin/inventory/imports").with(user("admin").roles("ADMIN")).with(csrf()))
                .andExpect(status().isOk());
    }

    @Test
    void adminStillNeedsCsrfToImportStock() throws Exception {
        mvc.perform(post("/api/v1/admin/inventory/imports").with(user("admin").roles("ADMIN")))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("CSRF_INVALID"));
    }
}
