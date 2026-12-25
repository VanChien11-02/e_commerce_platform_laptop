package com.laptopstore.user.service;

import com.laptopstore.common.exception.ValidationException;
import jakarta.validation.Validator;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

final class UserValidation {
    private final Map<String, String> errors = new HashMap<>();

    void check(Validator validator, Object input) {
        for (var violation : validator.validate(input)) {
            errors.put(violation.getPropertyPath().toString(), violation.getMessage());
        }
    }

    void checkNewPassword(String field, String password) {
        if (password == null || password.codePointCount(0, password.length()) < 12
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            errors.put(field, "Mật khẩu cần ít nhất 12 ký tự và tối đa 72 byte UTF-8.");
        }
    }

    void throwIfInvalid() {
        if (!errors.isEmpty()) {
            throw new ValidationException(errors);
        }
    }
}
