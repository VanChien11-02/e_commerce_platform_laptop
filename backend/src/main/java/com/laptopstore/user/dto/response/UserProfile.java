package com.laptopstore.user.dto.response;

import com.laptopstore.user.entity.UserRole;
import java.time.Instant;

public record UserProfile(Long id, String email, String fullName, String phone, String address,
                          UserRole role, Instant createdAt) {
}
