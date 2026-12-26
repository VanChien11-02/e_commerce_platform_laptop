package com.laptopstore.user.api;

import com.fasterxml.jackson.annotation.JsonIgnore;

public record LoginAccount(Long id, @JsonIgnore String passwordHash, boolean enabled) {
    @Override
    public String toString() {
        return "LoginAccount[redacted]";
    }
}
