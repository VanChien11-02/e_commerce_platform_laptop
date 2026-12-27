package com.laptopstore.catalog;

import com.laptopstore.auth.api.SessionValidationApi;
import com.laptopstore.catalog.controller.AdminCatalogController;
import com.laptopstore.catalog.controller.CatalogController;
import com.laptopstore.catalog.dto.AdminVariantResponse;
import com.laptopstore.catalog.dto.CatalogMetadataResponse;
import com.laptopstore.catalog.dto.PublicProductDetailResponse;
import com.laptopstore.catalog.entity.GpuType;
import com.laptopstore.catalog.exception.CatalogErrorCode;
import com.laptopstore.catalog.service.CatalogService;
import com.laptopstore.common.exception.AppException;
import com.laptopstore.common.exception.GlobalExceptionHandler;
import com.laptopstore.config.SecurityConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({CatalogController.class, AdminCatalogController.class})
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class CatalogControllerTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    JwtDecoder decoder;

    @MockitoBean
    SessionValidationApi sessions;

    @MockitoBean
    CatalogService catalogService;

    @Test
    @WithMockUser
    void metadataReturnsBrandsCategoriesCpusGpus() throws Exception {
        when(catalogService.getMetadata()).thenReturn(new CatalogMetadataResponse(
            List.of(new CatalogMetadataResponse.BrandItem(1L, "Dell")),
            List.of(new CatalogMetadataResponse.CategoryItem(1L, "Lập trình")),
            List.of(new CatalogMetadataResponse.CpuItem(1L, "Intel", "Core i5", "13420H")),
            List.of(new CatalogMetadataResponse.GpuItem(1L, "Intel", "Iris Xe Graphics", GpuType.INTEGRATED))
        ));

        mvc.perform(get("/api/v1/catalog/metadata"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.brands[0].name").value("Dell"))
            .andExpect(jsonPath("$.gpus[0].type").value("INTEGRATED"));
    }

    @Test
    @WithMockUser
    void publicProductDetailExposesOnlyAvailableQty() throws Exception {
        when(catalogService.getPublicProductDetail("dell-a15-gen13")).thenReturn(new PublicProductDetailResponse(
            1L, "dell-a15-gen13", "Dell A15 Gen 13", 1L, "Dell", "Desc", "15.6 FHD", 1400,
            List.of(1L), List.of(),
            List.of(new PublicProductDetailResponse.PublicVariantItem(
                10L, "A15-32", 1L, "Intel", "Core i5", "13420H", 32, 512,
                1L, "Intel", "Iris Xe Graphics", GpuType.INTEGRATED, "Bạc",
                17_900_000L, null, 17_900_000L, 12, 1L
            ))
        ));

        mvc.perform(get("/api/v1/products/dell-a15-gen13"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.variants[0].sku").value("A15-32"))
            .andExpect(jsonPath("$.variants[0].availableQty").value(1))
            .andExpect(jsonPath("$.variants[0].onHand").doesNotExist())
            .andExpect(jsonPath("$.variants[0].temporaryQty").doesNotExist())
            .andExpect(jsonPath("$.variants[0].confirmedQty").doesNotExist());
    }

    @Test
    @WithMockUser
    void missingSlugReturns404ApiError() throws Exception {
        when(catalogService.getPublicProductDetail("missing"))
            .thenThrow(new AppException(CatalogErrorCode.CATALOG_NOT_FOUND));

        mvc.perform(get("/api/v1/products/missing"))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("CATALOG_NOT_FOUND"));
    }

    @Test
    void anonymousCannotCreateAdminProduct() throws Exception {
        mvc.perform(post("/api/v1/admin/products")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "CUSTOMER")
    void customerCannotCreateAdminProduct() throws Exception {
        mvc.perform(post("/api/v1/admin/products")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
            .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void adminPatchActiveRequiresNonNullActiveField() throws Exception {
        mvc.perform(patch("/api/v1/admin/variants/10/active")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
            .andExpect(jsonPath("$.fieldErrors.active").exists());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void adminPatchActiveReturnsUpdatedVariant() throws Exception {
        when(catalogService.setVariantActive(10L, false)).thenReturn(new AdminVariantResponse(
            10L, 1L, "A15-32", 1L, "Intel", "Core i5", "13420H", 32, 512,
            1L, "Intel", "Iris Xe Graphics", GpuType.INTEGRATED, "Bạc",
            17_900_000L, null, 17_900_000L, 12, false, 2, 0, 1, 1
        ));

        mvc.perform(patch("/api/v1/admin/variants/10/active")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"active\":false}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.active").value(false))
            .andExpect(jsonPath("$.onHand").value(2));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void adminCreateProductValidatesMissingFields() throws Exception {
        when(catalogService.createProduct(any())).thenThrow(new AssertionError("Should fail validation before service"));

        mvc.perform(post("/api/v1/admin/products")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"\",\"slug\":\"\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
            .andExpect(jsonPath("$.fieldErrors.brandId").exists())
            .andExpect(jsonPath("$.fieldErrors.active").exists());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void knownDuplicateSlugReturns409ProductSlugExists() throws Exception {
        when(catalogService.createProduct(any()))
            .thenThrow(CatalogErrorCode.PRODUCT_SLUG_EXISTS.forField("slug"));

        mvc.perform(post("/api/v1/admin/products")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"brandId":1,"name":"Dell","slug":"dell-dup","active":true,"categoryIds":[1],"images":[]}
                    """))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("PRODUCT_SLUG_EXISTS"))
            .andExpect(jsonPath("$.fieldErrors.slug").exists());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void unknownDataIntegrityViolationReturns500WithoutLeakingSql() throws Exception {
        when(catalogService.createProduct(any()))
            .thenThrow(new DataIntegrityViolationException("secret SQL constraint detail"));

        var res = mvc.perform(post("/api/v1/admin/products")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"brandId":1,"name":"Dell","slug":"dell-err","active":true,"categoryIds":[1],"images":[]}
                    """))
            .andExpect(status().isInternalServerError())
            .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
            .andReturn();
        String body = res.getResponse().getContentAsString();
        org.assertj.core.api.Assertions.assertThat(body).doesNotContain("secret", "SQL");
    }
}
