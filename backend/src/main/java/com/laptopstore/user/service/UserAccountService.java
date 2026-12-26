package com.laptopstore.user.service;

import com.laptopstore.user.api.AccountAccessRevoked;
import com.laptopstore.user.api.LoginAccount;
import com.laptopstore.user.api.UserAccountApi;
import com.laptopstore.user.dto.request.UpdateProfileRequest;
import com.laptopstore.user.dto.response.UserProfile;
import com.laptopstore.user.entity.User;
import com.laptopstore.user.exception.EmailAlreadyExistsException;
import com.laptopstore.user.mapper.UserMapper;
import com.laptopstore.user.repository.UserRepository;
import jakarta.validation.Validator;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Service
public class UserAccountService implements UserAccountApi {
    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final Validator validator;
    private final Clock clock;
    private final ApplicationEventPublisher events;

    public UserAccountService(UserRepository users, PasswordEncoder passwords, Validator validator, Clock clock,
                              ApplicationEventPublisher events) {
        this.users = users;
        this.passwords = passwords;
        this.validator = validator;
        this.clock = clock;
        this.events = events;
    }

    @Override
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public boolean resetPassword(Long id, String newPassword) {
        var validation = new UserValidation();
        validation.checkNewPassword("newPassword", newPassword);
        validation.throwIfInvalid();
        var user = users.findByIdForUpdate(id).filter(User::canLogin).orElseThrow();
        if (passwords.matches(newPassword, user.getPasswordHash())) return false;
        user.changePasswordHash(passwords.encode(newPassword));
        events.publishEvent(new AccountAccessRevoked(id));
        return true;
    }

    @Override
    public Optional<LoginAccount> findLogin(String email) {
        if (email.indexOf('\0') >= 0) return Optional.empty();
        return users.findLoginSnapshot(User.normalizeEmail(email));
    }

    @Override
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public Optional<UserProfile> lockForLogin(Long id, String verifiedHash) {
        return users.findByIdForUpdate(id).filter(User::canLogin)
                .filter(user -> user.getPasswordHash().equals(verifiedHash)).map(UserMapper::toProfile);
    }

    @Override
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public Optional<UserProfile> lockForSession(Long id) {
        return users.findByIdForUpdate(id).filter(User::canLogin).map(UserMapper::toProfile);
    }

    @Override
    public Optional<UserProfile> activeProfile(Long id) {
        return users.findById(id).filter(User::canLogin).map(UserMapper::toProfile);
    }

    @Override
    @Transactional
    public UserProfile createCustomer(String email, String password, String fullName, String phone, String address) {
        var account = new CustomerEmail(StringUtils.hasText(email) ? User.normalizeEmail(email) : null);
        var profile = new UpdateProfileRequest(fullName, phone, address);
        var validation = new UserValidation();
        validation.check(validator, account);
        validation.check(validator, profile);
        validation.checkNewPassword("password", password);
        validation.throwIfInvalid();

        var customer = User.customer(account.email(), passwords.encode(password), profile.fullName(),
                profile.phone(), profile.address(), clock.instant().truncatedTo(ChronoUnit.MICROS));
        try {
            return UserMapper.toProfile(users.saveAndFlush(customer));
        } catch (DataIntegrityViolationException failure) {
            if (failure.getCause() instanceof ConstraintViolationException violation
                    && "23505".equals(violation.getSQLState())
                    && "users_email_ci".equals(violation.getConstraintName())) {
                throw new EmailAlreadyExistsException();
            }
            throw failure;
        }
    }

    private record CustomerEmail(
            @Pattern(regexp = "[^\\x00]*", message = "Email không hợp lệ.")
            @NotNull(message = "Cần nhập email.") @Email(message = "Email không hợp lệ.") String email) {
    }
}
