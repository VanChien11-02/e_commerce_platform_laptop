package com.laptopstore.inventory;

import com.laptopstore.auth.api.SessionValidationApi;
import com.laptopstore.catalog.exception.CatalogInventoryConflictAdvice;
import com.laptopstore.common.exception.GlobalExceptionHandler;
import com.laptopstore.common.identity.CurrentUser;
import com.laptopstore.common.identity.CurrentUserProvider;
import com.laptopstore.config.SecurityConfig;
import com.laptopstore.inventory.controller.AdminInventoryController;
import com.laptopstore.inventory.dto.ImportStockBatchResponse;
import com.laptopstore.inventory.service.InventoryService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(AdminInventoryController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class, CatalogInventoryConflictAdvice.class})
class InventoryControllerTest {

    @Autowired MockMvc mvc;
    @MockitoBean JwtDecoder decoder;
    @MockitoBean SessionValidationApi sessions;
    @MockitoBean CurrentUserProvider currentUserProvider;
    @MockitoBean InventoryService inventoryService;

    @Test
    void anonymousCannotImportStock() throws Exception {
        mvc.perform(post("/api/v1/admin/inventory/imports")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "CUSTOMER")
    void customerCannotAccessAdminInventory() throws Exception {
        mvc.perform(get("/api/v1/admin/inventory")).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/admin/suppliers")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
            .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "admin@test.vn", roles = "ADMIN")
    void supplierValidationRejectsOverLengthFieldsAndMissingActive() throws Exception {
        String longCode = "C".repeat(41);
        String longPhone = "9".repeat(21);
        mvc.perform(post("/api/v1/admin/suppliers")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"code":"%s","name":"Test","phone":"%s"}
                    """.formatted(longCode, longPhone)))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
            .andExpect(jsonPath("$.fieldErrors.code").exists())
            .andExpect(jsonPath("$.fieldErrors.phone").exists())
            .andExpect(jsonPath("$.fieldErrors.active").exists());
    }

    @Test
    @WithMockUser(username = "admin@test.vn", roles = "ADMIN")
    void patchSupplierActiveRejectsMissingActive() throws Exception {
        mvc.perform(patch("/api/v1/admin/suppliers/1/active")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.fieldErrors.active").exists());
    }

    @Test
    @WithMockUser(username = "admin@test.vn", roles = "ADMIN")
    void importRejectsNullLineElementAndMissingSupplier() throws Exception {
        mvc.perform(post("/api/v1/admin/inventory/imports")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"referenceCode":"LO-01","lines":[null]}
                    """))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
            .andExpect(jsonPath("$.fieldErrors.supplierId").exists());
    }

    @Test
    @WithMockUser(username = "admin@test.vn", roles = "ADMIN")
    void importReturns201WhenNewAnd200WhenReplayed() throws Exception {
        when(currentUserProvider.require()).thenReturn(new CurrentUser(9L, "ADMIN", UUID.randomUUID()));
        String body = """
            {"supplierId":1,"referenceCode":"LO-OK","lines":[{"variantId":10,"quantity":2,"unitCost":15000000}]}
            """;

        when(inventoryService.importStockBatch(eq(9L), any()))
            .thenReturn(new ImportStockBatchResponse("LO-OK", 1L, false, List.of()));
        mvc.perform(post("/api/v1/admin/inventory/imports")
                .with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.replayed").value(false));

        when(inventoryService.importStockBatch(eq(9L), any()))
            .thenReturn(new ImportStockBatchResponse("LO-OK", 1L, true, List.of()));
        mvc.perform(post("/api/v1/admin/inventory/imports")
                .with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.replayed").value(true));
    }

    @Test
    @WithMockUser(username = "admin@test.vn", roles = "ADMIN")
    void adjustStockRejectsBlankReason() throws Exception {
        mvc.perform(post("/api/v1/admin/inventory/adjustments")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"variantId":10,"delta":-1,"reason":"   "}
                    """))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.fieldErrors.reason").exists());
    }
}
