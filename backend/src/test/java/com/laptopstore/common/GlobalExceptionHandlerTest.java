package com.laptopstore.common;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.UncategorizedDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void mapsAppException() {
        ResponseEntity<ApiError> res = handler.handleAppException(
            new AppException(HttpStatus.CONFLICT, "STOCK_UNAVAILABLE", "Hết A32")
        );
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(res.getBody()).isNotNull();
        assertThat(res.getBody().code()).isEqualTo("STOCK_UNAVAILABLE");
    }

    @Test
    void mapsKnownDatabaseIntegrityViolationsToSpecificCodes() {
        ResponseEntity<ApiError> dupReview = handler.handleConflict(
            new DataIntegrityViolationException("duplicate key violates unique constraint \"reviews_order_item_id_key\"")
        );
        assertThat(dupReview.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(dupReview.getBody().code()).isEqualTo("ALREADY_REVIEWED");

        ResponseEntity<ApiError> dupHistory = handler.handleConflict(
            new DataIntegrityViolationException("duplicate key violates unique constraint \"order_status_history_order_id_status_key\"")
        );
        assertThat(dupHistory.getBody().code()).isEqualTo("INVALID_TRANSITION");

        ResponseEntity<ApiError> dupMovement = handler.handleConflict(
            new DataIntegrityViolationException("duplicate key violates unique constraint \"stock_movements_order_id_variant_id_kind_key\"")
        );
        assertThat(dupMovement.getBody().code()).isEqualTo("STOCK_MOVEMENT_ALREADY_RECORDED");

        ResponseEntity<ApiError> locked = handler.handleConflict(
            new DataIntegrityViolationException("ERROR: TRANSFER_LOCKED")
        );
        assertThat(locked.getBody().code()).isEqualTo("TRANSFER_LOCKED");
    }

    @Test
    void mapsUncategorizedPostgresRaiseExceptions() {
        UncategorizedDataAccessException stockEx = new UncategorizedDataAccessException("ERROR: STOCK_UNAVAILABLE", null) {};
        ResponseEntity<ApiError> res = handler.handleUncategorizedDataAccess(stockEx);
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(res.getBody().code()).isEqualTo("STOCK_UNAVAILABLE");

        UncategorizedDataAccessException invalidEx = new UncategorizedDataAccessException("ERROR: INVALID_STOCK_REQUEST", null) {};
        ResponseEntity<ApiError> invalidRes = handler.handleUncategorizedDataAccess(invalidEx);
        assertThat(invalidRes.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(invalidRes.getBody().code()).isEqualTo("INVALID_STOCK_REQUEST");
    }
}
