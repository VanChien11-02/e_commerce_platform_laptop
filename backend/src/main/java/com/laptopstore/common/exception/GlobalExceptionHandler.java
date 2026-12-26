package com.laptopstore.common.exception;

import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalExceptionHandler {
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiError> invalidJson() {
        return validation(new ValidationException(java.util.Map.of()));
    }

    @ExceptionHandler
    public ResponseEntity<ApiError> validation(ValidationException error) {
        return ResponseEntity.badRequest().body(new ApiError(
                400, "VALIDATION_ERROR", "Dữ liệu không hợp lệ.", error.fieldErrors()));
    }
}
