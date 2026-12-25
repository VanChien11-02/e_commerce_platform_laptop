package com.laptopstore.user.api;

import com.laptopstore.user.dto.response.UserProfile;

public interface UserAccountApi {
    UserProfile createCustomer(String email, String password, String fullName, String phone, String address);
}
