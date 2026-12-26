package com.laptopstore.catalog.exception;

import com.laptopstore.common.exception.ApiError;
import java.util.Arrays;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Fallback mapping DB constraint violations to HTTP 409 for catalog and inventory APIs
 * (covers imports, native SQL, and commit-time flushes without touching TV1's common.exception package).
 */
@RestControllerAdvice(basePackages = {"com.laptopstore.catalog", "com.laptopstore.inventory"})
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CatalogInventoryConflictAdvice {
    private static final Logger LOG = LoggerFactory.getLogger(CatalogInventoryConflictAdvice.class);

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiError> handleConflict(DataIntegrityViolationException ex) {
        var cause = NestedExceptionUtils.getMostSpecificCause(ex);
        var location = Arrays.stream(ex.getStackTrace())
            .filter(frame -> frame.getClassName().startsWith("com.laptopstore.")).findFirst().orElse(null);
        LOG.warn("Data integrity violation in catalog/inventory: {} at {}", cause.getClass().getName(), location);
        return ResponseEntity.status(CatalogErrorCode.DATA_CONFLICT.status())
            .contentType(MediaType.APPLICATION_JSON)
            .body(ApiError.of(CatalogErrorCode.DATA_CONFLICT));
    }
}
