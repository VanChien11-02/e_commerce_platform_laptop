package com.laptopstore.user.api;

import com.laptopstore.user.dto.response.UserProfile;
import java.util.Optional;

public interface UserAccountApi {
    UserProfile createCustomer(String email, String password, String fullName, String phone, String address);

    Optional<LoginAccount> findLogin(String email);

    Optional<UserProfile> lockForLogin(Long id, String verifiedHash);

    Optional<UserProfile> lockForSession(Long id);

    Optional<UserProfile> activeProfile(Long id);

    boolean resetPassword(Long id, String newPassword);
}
