package com.laptopstore.user.service;

import com.laptopstore.common.exception.ValidationException;
import com.laptopstore.user.api.UserAccountApi;
import com.laptopstore.user.api.LoginAccount;
import com.laptopstore.user.dto.response.UserProfile;
import com.laptopstore.user.entity.User;
import com.laptopstore.user.exception.EmailAlreadyExistsException;
import com.laptopstore.user.mapper.UserMapper;
import com.laptopstore.user.repository.UserRepository;
import jakarta.validation.Validator;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.HashMap;
import java.util.Map;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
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

    public UserAccountService(UserRepository users, PasswordEncoder passwords, Validator validator, Clock clock) {
        this.users = users;
        this.passwords = passwords;
        this.validator = validator;
        this.clock = clock;
    }

    @Override
    public Optional<LoginAccount> findLogin(String email) {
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
        var details = new CustomerDetails(StringUtils.hasText(email) ? User.normalizeEmail(email) : null,
                fullName == null ? null : fullName.strip(), StringUtils.hasText(phone) ? phone : null,
                address == null ? null : address.strip());
        validate(details, password);

        var customer = User.customer(details.email(), passwords.encode(password), details.fullName(),
                details.phone(), details.address(), clock.instant().truncatedTo(ChronoUnit.MICROS));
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

    private void validate(CustomerDetails details, String password) {
        Map<String, String> errors = new HashMap<>();
        for (var violation : validator.validate(details)) {
            errors.put(violation.getPropertyPath().toString(), violation.getMessage());
        }
        if (password == null || password.codePointCount(0, password.length()) < 12
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            errors.put("password", "Mật khẩu cần ít nhất 12 ký tự và tối đa 72 byte UTF-8.");
        }
        if (!errors.isEmpty()) {
            throw new ValidationException(errors);
        }
    }

    private record CustomerDetails(
            @NotNull(message = "Cần nhập email.") @Email(message = "Email không hợp lệ.") String email,
            @NotBlank(message = "Cần nhập họ tên.") String fullName,
            @NotNull(message = "Cần nhập số điện thoại.")
            @Pattern(regexp = "[0-9]{9,20}", message = "Số điện thoại cần có 9–20 chữ số.") String phone,
            String address) {
    }
}
