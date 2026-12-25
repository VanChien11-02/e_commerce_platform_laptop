package com.laptopstore.auth.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;

public record RegisterRequest(String email, @JsonProperty(access = JsonProperty.Access.WRITE_ONLY) String password,
                              String fullName, String phone, String address) {
    @Override
    public String toString() {
        return "RegisterRequest[redacted]";
    }
}
