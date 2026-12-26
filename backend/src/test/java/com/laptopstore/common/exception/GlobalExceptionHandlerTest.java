package com.laptopstore.common.exception;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.InternalAuthenticationServiceException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.*;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class GlobalExceptionHandlerTest {
    enum Payment implements ErrorCode {
        DUPLICATE_BANK_REF;
        public String code() { return name(); }
        public HttpStatus status() { return HttpStatus.CONFLICT; }
        public String message() { return "Trùng mã giao dịch."; }
    }

    enum Inventory implements ErrorCode {
        INSUFFICIENT_STOCK;
        public String code() { return name(); }
        public HttpStatus status() { return HttpStatus.CONFLICT; }
        public String message() { return "Không đủ hàng."; }
    }

    record Input(@NotBlank String name, @Min(1) int count) {}

    @TestComponent
    @RestController
    static class Fixture {
        @GetMapping("/query")
        int query(@RequestParam("limit") @Min(1) int limit) { return limit; }

        @PostMapping(value = "/body", consumes = "application/json")
        void body(@Valid @RequestBody Input input) {}

        @GetMapping("/error/{type}")
        void fail(@PathVariable String type) {
            switch (type) {
                case "payment" -> throw new AppException(Payment.DUPLICATE_BANK_REF);
                case "inventory" -> throw new AppException(Inventory.INSUFFICIENT_STOCK, Map.of("count", "Không đủ hàng."));
                case "data" -> throw new DataIntegrityViolationException("secret");
                case "login" -> throw new InternalAuthenticationServiceException("secret",
                        new DataIntegrityViolationException("secret"));
                default -> throw new IllegalStateException("secret");
            }
        }
    }

    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new Fixture())
            .setControllerAdvice(new GlobalExceptionHandler()).build();

    private ResultActions check(ResultActions request, int statusCode, String errorCode) throws Exception {
        return request.andExpect(status().is(statusCode))
                .andExpect(jsonPath("$.status").value(statusCode))
                .andExpect(jsonPath("$.code").value(errorCode))
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andExpect(jsonPath("$.fieldErrors").isMap())
                .andExpect(content().string(not(containsString("secret"))));
    }

    @Test
    void independentModulesUseTheSameAdvice() throws Exception {
        check(mvc.perform(get("/error/payment")), 409, "DUPLICATE_BANK_REF");
        check(mvc.perform(get("/error/inventory")), 409, "INSUFFICIENT_STOCK")
                .andExpect(jsonPath("$.fieldErrors.count").value("Không đủ hàng."));
    }

    @Test
    void separatesSyntaxAndRequestValidation() throws Exception {
        check(body("{"), 400, "MALFORMED_JSON");
        check(body(""), 400, "VALIDATION_ERROR");
        check(body("{\"count\":\"secret\"}"), 400, "VALIDATION_ERROR");
        check(body("{}"), 400, "VALIDATION_ERROR")
                .andExpect(jsonPath("$.fieldErrors.name").exists())
                .andExpect(jsonPath("$.fieldErrors.count").exists());
        check(mvc.perform(get("/query")), 400, "VALIDATION_ERROR")
                .andExpect(jsonPath("$.fieldErrors.limit").exists());
        for (String limit : new String[]{"secret", "0"}) {
            check(mvc.perform(get("/query").param("limit", limit)), 400, "VALIDATION_ERROR")
                    .andExpect(jsonPath("$.fieldErrors.limit").exists());
        }
    }

    private ResultActions body(String json) throws Exception {
        return mvc.perform(post("/body").contentType(MediaType.APPLICATION_JSON).content(json));
    }

    @Test
    void keepsHttpStatusAndHeaders() throws Exception {
        check(mvc.perform(get("/missing")), 404, "RESOURCE_NOT_FOUND");
        check(mvc.perform(get("/body")), 405, "METHOD_NOT_ALLOWED")
                .andExpect(header().string("Allow", containsString("POST")));
        check(mvc.perform(get("/query").param("limit", "1").accept(MediaType.APPLICATION_XML)), 406, "NOT_ACCEPTABLE");
        check(mvc.perform(post("/body").contentType(MediaType.TEXT_PLAIN).content("secret")),
                415, "UNSUPPORTED_MEDIA_TYPE");
    }

    @Test
    void hidesInternalErrors() throws Exception {
        check(mvc.perform(get("/error/login").accept(MediaType.APPLICATION_XML)), 500, "INTERNAL_ERROR");
        check(mvc.perform(get("/error/data")), 500, "INTERNAL_ERROR");
        check(mvc.perform(get("/error/unexpected")), 500, "INTERNAL_ERROR");
    }
}
