package com.laptopstore.common.exception;

import java.util.Map;

public record ApiError(int status, String code, String message, Map<String, String> fieldErrors) {
    public ApiError {
        fieldErrors = Map.copyOf(fieldErrors);
    }

    public static ApiError of(ErrorCode error) {
        return of(error, Map.of());
    }

    public static ApiError of(ErrorCode error, Map<String, String> fields) {
        return new ApiError(error.status().value(), error.code(), error.message(), fields);
    }

    public static ApiError from(AppException failure) {
        return of(failure.errorCode(), failure.fieldErrors());
    }
}
