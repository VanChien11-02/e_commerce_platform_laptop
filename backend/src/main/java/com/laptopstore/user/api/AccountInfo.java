package com.laptopstore.user.api;

import com.laptopstore.user.entity.UserRole;

public record AccountInfo(Long id, UserRole role, boolean enabled) {
}
