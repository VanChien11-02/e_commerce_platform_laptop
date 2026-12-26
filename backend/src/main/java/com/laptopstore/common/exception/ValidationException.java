package com.laptopstore.common.exception;

import java.util.Map;

public class ValidationException extends AppException {
    public ValidationException(Map<String, String> fieldErrors) {
        super(CommonErrorCode.VALIDATION_ERROR, fieldErrors);
    }
}
