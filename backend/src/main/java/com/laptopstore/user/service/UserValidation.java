package com.laptopstore.user.service;

import com.laptopstore.common.exception.ValidationException;
import com.laptopstore.common.identity.PasswordPolicy;
import jakarta.validation.Validator;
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
        if (!PasswordPolicy.validNewPassword(password)) {
            errors.put(field, "Mật khẩu cần ít nhất 8 ký tự và tối đa 72 byte UTF-8 sau khi bỏ khoảng trắng hai đầu.");
        }
    }

    void throwIfInvalid() {
        if (!errors.isEmpty()) {
            throw new ValidationException(errors);
        }
    }
}
