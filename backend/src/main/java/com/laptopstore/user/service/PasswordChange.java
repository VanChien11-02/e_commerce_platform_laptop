package com.laptopstore.user.service;

import com.laptopstore.common.identity.PasswordPolicy;
import com.laptopstore.user.api.AccountAccessRevoked;
import com.laptopstore.user.entity.User;
import com.laptopstore.user.exception.UserErrorCode;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;

final class PasswordChange {
    private PasswordChange() {}

    static void apply(User user, String newPassword, PasswordEncoder passwords, ApplicationEventPublisher events) {
        // Compare the value we will store, without the legacy raw-password fallback used at login.
        var normalized = PasswordPolicy.trim(newPassword);
        if (passwords.matches(normalized, user.getPasswordHash())) {
            throw UserErrorCode.samePassword();
        }
        user.changePasswordHash(passwords.encode(normalized));
        events.publishEvent(new AccountAccessRevoked(user.getId()));
    }
}
