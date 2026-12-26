package com.laptopstore.security.exception;

import com.laptopstore.common.exception.ErrorCode;
import org.springframework.http.HttpStatus;

public enum SecurityErrorCode implements ErrorCode {
    UNAUTHENTICATED(HttpStatus.UNAUTHORIZED, "Cần đăng nhập lại."),
    INVALID_TOKEN(HttpStatus.UNAUTHORIZED, "Cần đăng nhập lại."),
    TOKEN_EXPIRED(HttpStatus.UNAUTHORIZED, "Cần đăng nhập lại."),
    SESSION_REVOKED(HttpStatus.UNAUTHORIZED, "Cần đăng nhập lại."),
    CSRF_INVALID(HttpStatus.FORBIDDEN, "Yêu cầu bị từ chối."),
    ACCESS_DENIED(HttpStatus.FORBIDDEN, "Yêu cầu bị từ chối.");

    private final HttpStatus status;
    private final String message;

    SecurityErrorCode(HttpStatus status, String message) {
        this.status = status;
        this.message = message;
    }

    @Override
    public HttpStatus status() {
        return status;
    }

    @Override
    public String code() {
        return name();
    }

    @Override
    public String message() {
        return message;
    }
}
