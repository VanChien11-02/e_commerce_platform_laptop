package com.laptopstore.common.exception;

import com.laptopstore.user.exception.EmailAlreadyExistsException;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalExceptionHandler {
    @ExceptionHandler
    public ResponseEntity<ApiError> validation(ValidationException error) {
        return ResponseEntity.badRequest().body(new ApiError(
                400, "VALIDATION_ERROR", "Dữ liệu không hợp lệ.", error.fieldErrors()));
    }

    @ExceptionHandler
    public ResponseEntity<ApiError> emailExists(EmailAlreadyExistsException error) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(new ApiError(
                409, "EMAIL_EXISTS", "Email đã được sử dụng.", Map.of()));
    }
}
