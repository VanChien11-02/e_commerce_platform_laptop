package com.laptopstore.common;

import com.laptopstore.config.SecurityConfig;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import java.sql.SQLException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.UncategorizedSQLException;
import org.springframework.orm.jpa.JpaSystemException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = GlobalExceptionHandlerTest.TestController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class, GlobalExceptionHandlerTest.TestController.class})
class GlobalExceptionHandlerTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void appExceptionReturnsMatchingStatusCodeAndMessage() throws Exception {
        mvc.perform(get("/test-errors/app").with(user("tester")))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.status").value(409))
            .andExpect(jsonPath("$.code").value("DUPLICATE_BANK_REF"))
            .andExpect(jsonPath("$.message").value("Mã giao dịch đã tồn tại."))
            .andExpect(jsonPath("$.fieldErrors").isMap());
    }

    @Test
    void invalidRequestBodyReturnsValidationErrorWithFieldErrors() throws Exception {
        mvc.perform(post("/test-errors/validate")
                .with(user("tester"))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"bankReference\":\"\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.status").value(400))
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
            .andExpect(jsonPath("$.fieldErrors.bankReference").exists());
    }

    @Test
    void malformedJsonReturnsBadRequest() throws Exception {
        mvc.perform(post("/test-errors/validate")
                .with(user("tester"))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{bad-json"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.status").value(400))
            .andExpect(jsonPath("$.code").value("MALFORMED_JSON"));
    }

    @Test
    void missingRequestParameterReturnsBadRequest() throws Exception {
        mvc.perform(get("/test-errors/param").with(user("tester")))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.status").value(400))
            .andExpect(jsonPath("$.code").value("MISSING_PARAMETER"));
    }

    @Test
    void typeMismatchReturnsInvalidParameter() throws Exception {
        mvc.perform(get("/test-errors/param").param("id", "abc").with(user("tester")))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.status").value(400))
            .andExpect(jsonPath("$.code").value("INVALID_PARAMETER"));
    }

    @Test
    void methodParameterValidationReturnsValidationError() throws Exception {
        mvc.perform(get("/test-errors/method-param").param("qty", "0").with(user("tester")))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.status").value(400))
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
            .andExpect(jsonPath("$.fieldErrors.qty").exists());
    }

    @Test
    void transferLockedIntegrityViolationMapsToTransferLockedCode() throws Exception {
        mvc.perform(get("/test-errors/integrity").param("kind", "locked").with(user("tester")))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.status").value(409))
            .andExpect(jsonPath("$.code").value("TRANSFER_LOCKED"));
    }

    @Test
    void duplicateBankReferenceConstraintMapsToDuplicateBankRefCode() throws Exception {
        mvc.perform(get("/test-errors/integrity").param("kind", "bank-ref").with(user("tester")))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.status").value(409))
            .andExpect(jsonPath("$.code").value("DUPLICATE_BANK_REF"));
    }

    @Test
    void duplicateRefundReferenceConstraintMapsToDuplicateRefundRefCode() throws Exception {
        mvc.perform(get("/test-errors/integrity").param("kind", "refund-ref").with(user("tester")))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.status").value(409))
            .andExpect(jsonPath("$.code").value("DUPLICATE_REFUND_REF"));
    }

    @Test
    void genericDataIntegrityViolationMapsToDataConflict() throws Exception {
        mvc.perform(get("/test-errors/integrity").param("kind", "generic").with(user("tester")))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.status").value(409))
            .andExpect(jsonPath("$.code").value("DATA_CONFLICT"));
    }

    @Test
    void uncategorizedSqlExceptionWithTransferLockedMapsToConflict() throws Exception {
        mvc.perform(get("/test-errors/uncategorized").param("kind", "sql-locked").with(user("tester")))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.status").value(409))
            .andExpect(jsonPath("$.code").value("TRANSFER_LOCKED"));
    }

    @Test
    void jpaSystemExceptionWithTransferLockedMapsToConflict() throws Exception {
        mvc.perform(get("/test-errors/uncategorized").param("kind", "jpa-locked").with(user("tester")))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.status").value(409))
            .andExpect(jsonPath("$.code").value("TRANSFER_LOCKED"));
    }

    @Test
    void unrelatedUncategorizedSqlExceptionIsRethrown() {
        assertThatThrownBy(() ->
            mvc.perform(get("/test-errors/uncategorized").param("kind", "sql-other").with(user("tester")))
        )
            .hasCauseInstanceOf(UncategorizedSQLException.class)
            .hasMessageContaining("syntax error");
    }

    @TestConfiguration
    @RestController
    @RequestMapping("/test-errors")
    static class TestController {

        @GetMapping("/app")
        void app() {
            throw new AppException(HttpStatus.CONFLICT, "DUPLICATE_BANK_REF", "Mã giao dịch đã tồn tại.");
        }

        @PostMapping("/validate")
        String validate(@Valid @RequestBody SamplePayload payload) {
            return payload.bankReference();
        }

        @GetMapping("/param")
        long param(@RequestParam long id) {
            return id;
        }

        @GetMapping("/method-param")
        int methodParam(@RequestParam @Positive int qty) {
            return qty;
        }

        @GetMapping("/integrity")
        void integrity(@RequestParam String kind) {
            throw switch (kind) {
                case "locked" -> new DataIntegrityViolationException("ERROR: TRANSFER_LOCKED");
                case "bank-ref" -> new DataIntegrityViolationException(
                    "could not execute statement",
                    new RuntimeException("duplicate key value violates unique constraint \"bank_transactions_receiving_account_bank_reference_key\"")
                );
                case "refund-ref" -> new DataIntegrityViolationException(
                    "could not execute statement",
                    new RuntimeException("duplicate key value violates unique constraint \"bank_transactions_refund_reference_key\"")
                );
                default -> new DataIntegrityViolationException("some other constraint");
            };
        }

        @GetMapping("/uncategorized")
        void uncategorized(@RequestParam String kind) {
            throw switch (kind) {
                case "sql-locked" -> new UncategorizedSQLException(
                    "update",
                    "UPDATE bank_transactions",
                    new SQLException("ERROR: TRANSFER_LOCKED", "P0001")
                );
                case "jpa-locked" -> new JpaSystemException(
                    new RuntimeException("could not execute statement", new SQLException("ERROR: TRANSFER_LOCKED", "P0001"))
                );
                default -> new UncategorizedSQLException(
                    "query",
                    "SELECT broken",
                    new SQLException("ERROR: syntax error at end of input", "42601")
                );
            };
        }
    }

    record SamplePayload(@NotBlank(message = "Không được để trống.") String bankReference) {}
}
