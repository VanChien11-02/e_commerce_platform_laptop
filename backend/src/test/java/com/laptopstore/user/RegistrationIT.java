package com.laptopstore.user;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.laptopstore.IntegrationDatabase;
import com.laptopstore.common.exception.AppException;
import com.laptopstore.common.exception.GlobalExceptionHandler;
import com.laptopstore.config.PasswordConfig;
import com.laptopstore.user.api.UserAccountApi;
import com.laptopstore.user.dto.response.UserProfile;
import com.laptopstore.user.entity.UserRole;
import com.laptopstore.user.exception.UserErrorCode;
import com.laptopstore.user.repository.UserRepository;
import com.laptopstore.user.service.UserAccountService;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.validation.ValidationAutoConfiguration;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest(showSql = false)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("it")
@Import({UserAccountService.class, PasswordConfig.class, ValidationAutoConfiguration.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class RegistrationIT extends IntegrationDatabase {
    private static final String PASSWORD = " " + "a".repeat(10) + " ";

    @Autowired UserAccountApi accounts;
    @Autowired UserRepository users;
    @Autowired PasswordEncoder encoder;
    @Autowired TransactionTemplate transactions;
    @Autowired JdbcTemplate db;

    @Test
    void persistsCustomerWithTrimmedPasswordAndReturnsOnlyProfileFields() {
        var profile = register(" New@Example.org ");
        var user = users.findById(profile.id()).orElseThrow();

        assertThat(user.getEmail()).isEqualTo("new@example.org");
        assertThat(user.getFullName()).isEqualTo("An");
        assertThat(user.getPhone()).isEqualTo("012345678");
        assertThat(user.getAddress()).isNull();
        assertThat(user.getRole()).isEqualTo(UserRole.CUSTOMER);
        assertThat(user.canLogin()).isTrue();
        assertThat(user.getPasswordHash()).isNotEqualTo(PASSWORD);
        assertThat(encoder.matches(PASSWORD.trim(), user.getPasswordHash())).isTrue();
        assertThat(profile.address()).isNull();
        assertThat(profile.createdAt()).isNotNull();
        var json = new ObjectMapper().findAndRegisterModules().valueToTree(profile);
        assertThat(json.fieldNames()).toIterable().containsExactlyInAnyOrder(
                "id", "email", "fullName", "phone", "address", "role", "createdAt");
        assertThat(json.toString()).doesNotContain(PASSWORD, user.getPasswordHash());
    }

    @Test
    void disabledCustomerStillReservesEmail() {
        db.update("""
                insert into users (email, password_hash, full_name, deleted_at)
                values (' Disabled@example.org ', 'fixture', 'An', now())
                """);
        assertThatThrownBy(() -> register("disabled@EXAMPLE.org"))
                .isInstanceOfSatisfying(AppException.class,
                        error -> assertThat(error.errorCode()).isEqualTo(UserErrorCode.EMAIL_EXISTS));
    }

    @Test
    void concurrentRegistrationsCommitOnceAndReturnOneConflict() throws Exception {
        var start = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> race(start, "  Race@Example.org "));
            var second = pool.submit(() -> race(start, "race@example.org"));
            assertThat(java.util.List.of(first.get(30, TimeUnit.SECONDS), second.get(30, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder("CREATED", "EMAIL_EXISTS");
        }
        assertThat(db.queryForObject("select count(*) from users where email = 'race@example.org'",
                Integer.class)).isEqualTo(1);
    }

    private String race(CyclicBarrier start, String email) {
        try {
            return transactions.execute(status -> {
                try {
                    start.await(10, TimeUnit.SECONDS);
                } catch (Exception failure) {
                    throw new AssertionError(failure);
                }
                register(email);
                return "CREATED";
            });
        } catch (AppException failure) {
            var response = new GlobalExceptionHandler().application(failure);
            assertThat(response.getStatusCode().value()).isEqualTo(409);
            assertThat(response.getBody().status()).isEqualTo(409);
            assertThat(response.getBody().fieldErrors()).containsOnlyKeys("email");
            return response.getBody().code();
        }
    }

    private UserProfile register(String email) {
        return accounts.createCustomer(email, PASSWORD, " An ", "012345678", null);
    }
}
