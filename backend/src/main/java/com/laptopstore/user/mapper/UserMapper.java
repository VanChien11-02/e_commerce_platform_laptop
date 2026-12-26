package com.laptopstore.user.mapper;

import com.laptopstore.user.dto.response.AdminUser;
import com.laptopstore.user.dto.response.UserProfile;
import com.laptopstore.user.entity.User;

public final class UserMapper {
    private UserMapper() {
    }

    public static AdminUser toAdminUser(User user) {
        return new AdminUser(user.getId(), user.getEmail(), user.getFullName(), user.getPhone(),
                user.getAddress(), user.getRole(), user.getCreatedAt(), user.getDeletedAt());
    }

    public static UserProfile toProfile(User user) {
        return new UserProfile(user.getId(), user.getEmail(), user.getFullName(), user.getPhone(),
                user.getAddress(), user.getRole(), user.getCreatedAt());
    }
}
