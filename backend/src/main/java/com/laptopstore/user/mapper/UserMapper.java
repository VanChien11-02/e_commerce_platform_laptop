package com.laptopstore.user.mapper;

import com.laptopstore.user.dto.response.UserProfile;
import com.laptopstore.user.entity.User;

public final class UserMapper {
    private UserMapper() {
    }

    public static UserProfile toProfile(User user) {
        return new UserProfile(user.getId(), user.getEmail(), user.getFullName(), user.getPhone(),
                user.getAddress(), user.getRole(), user.getCreatedAt());
    }
}
