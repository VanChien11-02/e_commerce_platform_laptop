package com.laptopstore.user;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.laptopstore.auth.dto.request.RegisterRequest;
import com.laptopstore.common.exception.AppException;
import com.laptopstore.common.exception.GlobalExceptionHandler;
import com.laptopstore.common.exception.ValidationException;
import com.laptopstore.config.PasswordConfig;
import com.laptopstore.user.entity.User;
import com.laptopstore.user.entity.UserRole;
import com.laptopstore.user.exception.UserErrorCode;
import com.laptopstore.user.repository.UserRepository;
import com.laptopstore.user.service.UserAccountService;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import java.sql.SQLException;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RegistrationTest {
    private static final ValidatorFactory VALIDATORS = Validation.buildDefaultValidatorFactory();
    private static final String EMAIL = "customer@example.org";
    private static final String PASSWORD = " " + "a".repeat(10) + " ";
    private static final String PHONE = "012345678";

    private final UserRepository users = mock(UserRepository.class);
    private final UserAccountService accounts = new UserAccountService(
            users, new PasswordConfig().passwordEncoder(), VALIDATORS.getValidator(), java.time.Clock.systemUTC(),
            event -> {});

    @AfterAll
    static void closeValidators() {
        VALIDATORS.close();
    }

    @Test
    void acceptsExactly72Utf8BytesAndNormalizesCustomerDetails() {
        when(users.saveAndFlush(any(User.class))).thenAnswer(call -> call.getArgument(0));
        var profile = accounts.createCustomer(" Customer@EXAMPLE.org ", "\uFEFF" + "ệ".repeat(24) + "\u00a0",
                "  Nguyễn An  ", "1".repeat(20), "  Hà Nội  ");

        assertThat(profile.email()).isEqualTo(EMAIL);
        assertThat(profile.role()).isEqualTo(UserRole.CUSTOMER);
        assertThat(profile.fullName()).isEqualTo("Nguyễn An");
        assertThat(profile.phone()).isEqualTo("1".repeat(20));
        assertThat(profile.address()).isEqualTo("Hà Nội");
    }

    @Test
    void reportsAllInvalidFieldsWithoutEchoingValues() {
        var error = catchThrowableOfType(ValidationException.class,
                () -> accounts.createCustomer("bad-email", "short", "  ", null, null));
        var response = new GlobalExceptionHandler().application(error);

        assertThat(response.getStatusCode().value()).isEqualTo(400);
        var body = response.getBody();
        assertThat(body.status()).isEqualTo(400);
        assertThat(body.code()).isEqualTo("VALIDATION_ERROR");
        assertThat(body.message()).isNotBlank();
        assertThat(body.fieldErrors()).containsOnlyKeys("email", "password", "fullName", "phone");
        assertThat(body.toString()).doesNotContain("short", "bad-email");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void blankEmailAndPhoneHaveOnlyRequiredFieldMessages(String blank) {
        var error = catchThrowableOfType(ValidationException.class,
                () -> accounts.createCustomer(blank, PASSWORD, "An", blank, null));
        assertThat(error.fieldErrors()).containsOnlyKeys("email", "phone")
                .containsEntry("email", "Cần nhập email.")
                .containsEntry("phone", "Cần nhập số điện thoại.");
    }

    @Test
    void duplicateEmailMapsToConflictOnEmailFieldOnly() {
        var cause = new ConstraintViolationException("duplicate", new SQLException("duplicate", "23505"),
                "users_email_ci");
        when(users.saveAndFlush(any(User.class))).thenThrow(new DataIntegrityViolationException("insert failed", cause));
        var conflict = catchThrowableOfType(AppException.class,
                () -> accounts.createCustomer(EMAIL, PASSWORD, "An", PHONE, null));
        assertThat(conflict.errorCode()).isEqualTo(UserErrorCode.EMAIL_EXISTS);
        var response = new GlobalExceptionHandler().application(conflict);
        assertThat(response.getStatusCode().value()).isEqualTo(409);
        assertThat(response.getBody().fieldErrors()).containsOnlyKeys("email")
                .containsEntry("email", "Email đã được sử dụng.");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"12345678", "123456789012345678901", "+123456789", "1234a56789"})
    void phoneRequiresNineToTwentyDigits(String phone) {
        var error = catchThrowableOfType(ValidationException.class,
                () -> accounts.createCustomer(EMAIL, PASSWORD, "An", phone, null));
        assertThat(error.fieldErrors()).containsOnlyKeys("phone");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"1234567", "123456😀", " 123456😀\u00a0", "\uFEFF1234567", "        ",
            "ệệệệệệệệệệệệệệệệệệệệệệệệa",
            "1234567890123456789012345678901234567890123456789012345678901234567890123"})
    void countsPasswordCodePointsAndUtf8Bytes(String password) {
        var error = catchThrowableOfType(ValidationException.class,
                () -> accounts.createCustomer(EMAIL, password, "An", PHONE, null));
        assertThat(error.fieldErrors()).containsOnlyKeys("password");
    }

    @Test
    void acceptsEightCodePointsIncludingInternalSpaces() {
        when(users.saveAndFlush(any(User.class))).thenAnswer(call -> call.getArgument(0));
        assertThat(accounts.createCustomer(EMAIL, " 12345  😀 ", "An", PHONE, null).email()).isEqualTo(EMAIL);
    }

    @Test
    void requestKeepsPasswordForRegistrationOnly() throws Exception {
        var mapper = new ObjectMapper();
        var request = mapper.readValue("""
                {"password":" aaaaaaaaaa "}
                """, RegisterRequest.class);
        assertThat(request.password()).isEqualTo(PASSWORD);
        assertThat(request.toString()).doesNotContain(PASSWORD);
        assertThat(mapper.writeValueAsString(request)).doesNotContain("password", PASSWORD);
    }

    @ParameterizedTest
    @CsvSource({"23505, users_pkey", "23503, users_email_ci"})
    void otherConstraintViolationsAreNotEmailConflicts(String state, String constraint) {
        var cause = new ConstraintViolationException("duplicate", new SQLException("duplicate", state), constraint);
        var failure = new DataIntegrityViolationException("insert failed", cause);
        when(users.saveAndFlush(any(User.class))).thenThrow(failure);
        assertThatThrownBy(() -> accounts.createCustomer(EMAIL, PASSWORD, "An", PHONE, null))
                .isSameAs(failure);
    }
}
