package com.laptopstore.user.service;

import com.laptopstore.common.identity.CurrentUser;
import com.laptopstore.user.api.AccountAccessRevoked;
import com.laptopstore.user.dto.request.ChangePasswordRequest;
import com.laptopstore.user.dto.request.UpdateProfileRequest;
import com.laptopstore.user.dto.response.UserProfile;
import com.laptopstore.user.entity.User;
import com.laptopstore.user.exception.WrongPasswordException;
import com.laptopstore.user.mapper.UserMapper;
import com.laptopstore.user.repository.UserRepository;
import jakarta.validation.Validator;
import java.nio.charset.StandardCharsets;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.authentication.CredentialsExpiredException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserProfileService {
    private final UserRepository users;
    private final Validator validator;
    private final PasswordEncoder passwords;
    private final ApplicationEventPublisher events;

    public UserProfileService(UserRepository users, Validator validator, PasswordEncoder passwords,
                              ApplicationEventPublisher events) {
        this.users = users;
        this.validator = validator;
        this.passwords = passwords;
        this.events = events;
    }

    @Transactional
    public UserProfile update(CurrentUser current, UpdateProfileRequest request) {
        var validation = new UserValidation();
        validation.check(validator, request);
        validation.throwIfInvalid();

        var user = lockActive(current);
        user.updateProfile(request.fullName(), request.phone(), request.address());
        return UserMapper.toProfile(user);
    }

    @Transactional
    public void changePassword(CurrentUser current, ChangePasswordRequest request) {
        var validation = new UserValidation();
        validation.check(validator, request);
        validation.checkNewPassword("newPassword", request.newPassword());
        validation.throwIfInvalid();

        var user = lockActive(current);
        if (request.currentPassword().getBytes(StandardCharsets.UTF_8).length > 72
                || !passwords.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new WrongPasswordException();
        }
        user.changePasswordHash(passwords.encode(request.newPassword()));
        events.publishEvent(new AccountAccessRevoked(user.getId()));
    }

    private User lockActive(CurrentUser current) {
        return users.findByIdForUpdate(current.userId()).filter(User::canLogin)
                .orElseThrow(() -> new CredentialsExpiredException("Inactive account"));
    }
}
