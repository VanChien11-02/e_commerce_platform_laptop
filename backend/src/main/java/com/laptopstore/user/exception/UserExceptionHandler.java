package com.laptopstore.user.exception;

import com.laptopstore.common.exception.ApiError;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class UserExceptionHandler {
    @ExceptionHandler(UserManagementException.class)
    public ResponseEntity<ApiError> management(UserManagementException error) {
        var reason = error.reason;
        return ResponseEntity.status(reason.status).body(new ApiError(
                reason.status.value(), reason.name(), reason.message, Map.of()));
    }

    @ExceptionHandler(WrongPasswordException.class)
    public ResponseEntity<ApiError> wrongPassword() {
        return ResponseEntity.badRequest().body(new ApiError(
                400, "WRONG_PASSWORD", "Mật khẩu hiện tại không đúng.", Map.of()));
    }

    @ExceptionHandler(EmailAlreadyExistsException.class)
    public ResponseEntity<ApiError> emailExists(EmailAlreadyExistsException error) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(new ApiError(
                409, "EMAIL_EXISTS", "Email đã được sử dụng.", Map.of()));
    }
}
