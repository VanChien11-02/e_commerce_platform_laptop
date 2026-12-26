package com.laptopstore.common.exception;

import java.util.Map;

public class AppException extends RuntimeException {
    private final ErrorCode errorCode;
    private final Map<String, String> fieldErrors;

    public AppException(ErrorCode errorCode) {
        this(errorCode, Map.of(), null);
    }

    public AppException(ErrorCode errorCode, Map<String, String> fieldErrors) {
        this(errorCode, fieldErrors, null);
    }

    public AppException(ErrorCode errorCode, Throwable cause) {
        this(errorCode, Map.of(), cause);
    }

    private AppException(ErrorCode errorCode, Map<String, String> fieldErrors, Throwable cause) {
        super(errorCode.code(), cause);
        this.errorCode = errorCode;
        this.fieldErrors = Map.copyOf(fieldErrors);
    }

    public ErrorCode errorCode() { return errorCode; }
    public Map<String, String> fieldErrors() { return fieldErrors; }
}
