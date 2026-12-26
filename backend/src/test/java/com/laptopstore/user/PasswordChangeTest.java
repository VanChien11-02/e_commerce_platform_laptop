package com.laptopstore.user;

import com.laptopstore.common.exception.AppException;
import com.laptopstore.common.identity.CurrentUser;
import com.laptopstore.config.PasswordConfig;
import com.laptopstore.user.dto.request.ChangePasswordRequest;
import com.laptopstore.user.entity.User;
import com.laptopstore.user.exception.UserErrorCode;
import com.laptopstore.user.repository.UserRepository;
import com.laptopstore.user.service.UserAccountService;
import com.laptopstore.user.service.UserProfileService;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PasswordChangeTest {
    private static final ValidatorFactory VALIDATORS = Validation.buildDefaultValidatorFactory();
    private static final String PASSWORD = "1234 5678";
    private static final String PADDED = "\uFEFF" + PASSWORD + "\u00a0";

    private final CurrentUser current = new CurrentUser(1L, "CUSTOMER", UUID.randomUUID());
    private final UserRepository users = mock(UserRepository.class);
    private final ArrayList<Object> events = new ArrayList<>();
    private final PasswordConfig config = new PasswordConfig();
    private final UserProfileService profiles = new UserProfileService(
            users, VALIDATORS.getValidator(), config.passwordEncoder(), events::add);
    private final UserAccountService accounts = new UserAccountService(
            users, config.passwordEncoder(), VALIDATORS.getValidator(), Clock.systemUTC(), events::add);

    @AfterAll
    static void closeValidators() {
        VALIDATORS.close();
    }

    private User account(String stored) {
        var user = new User("an@example.org", new BCryptPasswordEncoder().encode(stored), "An", Instant.EPOCH);
        when(users.findByIdForUpdate(current.userId())).thenReturn(Optional.of(user));
        return user;
    }

    @Test
    void changeRejectsSameTrimmedPasswordBeforeUpdatingHashOrRevokingAccess() {
        var user = account(PASSWORD);
        var hash = user.getPasswordHash();
        var error = catchThrowableOfType(AppException.class,
                () -> profiles.changePassword(current, new ChangePasswordRequest(PASSWORD, PADDED)));
        assertThat(error.errorCode()).isEqualTo(UserErrorCode.PASSWORD_SAME_AS_CURRENT);
        assertThat(error.fieldErrors()).containsOnlyKeys("newPassword");
        assertThat(user.getPasswordHash()).isEqualTo(hash);
        assertThat(events).isEmpty();
    }

    @Test
    void resetRejectsSameTrimmedPasswordBeforeUpdatingHashOrRevokingAccess() {
        var user = account(PASSWORD);
        var hash = user.getPasswordHash();
        var error = catchThrowableOfType(AppException.class, () -> accounts.resetPassword(current.userId(), PADDED));
        assertThat(error.errorCode()).isEqualTo(UserErrorCode.PASSWORD_SAME_AS_CURRENT);
        assertThat(error.fieldErrors()).containsOnlyKeys("newPassword");
        assertThat(user.getPasswordHash()).isEqualTo(hash);
        assertThat(events).isEmpty();
    }

    @Test
    void legacyPasswordWithOuterSpacesCanBeReplacedByItsTrimmedForm() {
        var user = account(PADDED);
        profiles.changePassword(current, new ChangePasswordRequest(PADDED, PADDED));
        assertThat(config.passwordEncoder().matches(PASSWORD, user.getPasswordHash())).isTrue();
    }
}
