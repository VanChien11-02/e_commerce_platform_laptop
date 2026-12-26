package com.laptopstore.auth.dto.response;

import com.laptopstore.user.dto.response.UserProfile;

public record AuthResponse(String accessToken, String tokenType, long expiresIn, UserProfile user) {
    @Override
    public String toString() {
        return "AuthResponse[redacted]";
    }
}
