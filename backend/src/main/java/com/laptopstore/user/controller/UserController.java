package com.laptopstore.user.controller;

import com.laptopstore.common.identity.CurrentUserProvider;
import com.laptopstore.user.api.UserAccountApi;
import com.laptopstore.user.dto.response.UserProfile;
import org.springframework.security.authentication.CredentialsExpiredException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class UserController {
    private final CurrentUserProvider current;
    private final UserAccountApi accounts;

    public UserController(CurrentUserProvider current, UserAccountApi accounts) {
        this.current = current;
        this.accounts = accounts;
    }

    @GetMapping("/api/v1/users/me")
    public UserProfile me() {
        return accounts.activeProfile(current.require().userId())
                .orElseThrow(() -> new CredentialsExpiredException("Inactive account"));
    }
}
