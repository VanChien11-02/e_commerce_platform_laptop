package com.laptopstore.payment;

import com.laptopstore.common.AppException;
import com.laptopstore.payment.repository.PaymentActor;
import com.laptopstore.payment.repository.PaymentActorResolver;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentActorResolverTest {

    @Mock
    private JdbcTemplate jdbcTemplate;

    private PaymentActorResolver resolver;

    @BeforeEach
    void setUp() {
        resolver = new PaymentActorResolver(jdbcTemplate);
    }

    @Test
    @SuppressWarnings("unchecked")
    void resolvesAdminByTrimmedLowercaseEmail() {
        PaymentActor expected = new PaymentActor(1L, "admin@example.test", "ADMIN", true);
        when(jdbcTemplate.query(
            contains("lower(btrim(email))"),
            any(RowMapper.class),
            eq("admin@example.test")
        )).thenReturn(List.of(expected));

        Authentication auth = new UsernamePasswordAuthenticationToken(" Admin@Example.test ", "N/A", List.of());
        PaymentActor actual = resolver.resolve(auth);

        assertThat(actual).isEqualTo(expected);
        assertThat(actual.isAdmin()).isTrue();
    }

    @Test
    @SuppressWarnings("unchecked")
    void fallsBackToNumericIdWhenEmailLookupReturnsEmpty() {
        PaymentActor expected = new PaymentActor(42L, "buyer@example.test", "CUSTOMER", true);
        when(jdbcTemplate.query(
            contains("lower(btrim(email))"),
            any(RowMapper.class),
            eq("42")
        )).thenReturn(List.of());
        when(jdbcTemplate.query(
            contains("WHERE id = ?"),
            any(RowMapper.class),
            eq(42L)
        )).thenReturn(List.of(expected));

        Authentication auth = new UsernamePasswordAuthenticationToken("42", "N/A", List.of());
        PaymentActor actual = resolver.resolve(auth);

        assertThat(actual).isEqualTo(expected);
        assertThat(actual.isAdmin()).isFalse();
        verify(jdbcTemplate).query(contains("WHERE id = ?"), any(RowMapper.class), eq(42L));
    }

    @Test
    @SuppressWarnings("unchecked")
    void throwsForbiddenWhenAccountIsInactive() {
        PaymentActor inactive = new PaymentActor(7L, "locked@example.test", "CUSTOMER", false);
        when(jdbcTemplate.query(
            contains("lower(btrim(email))"),
            any(RowMapper.class),
            eq("locked@example.test")
        )).thenReturn(List.of(inactive));

        Authentication auth = new UsernamePasswordAuthenticationToken("locked@example.test", "N/A", List.of());

        assertThatThrownBy(() -> resolver.resolve(auth))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> {
                AppException appEx = (AppException) ex;
                assertThat(appEx.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                assertThat(appEx.getCode()).isEqualTo("ACCOUNT_DISABLED");
            });
    }

    @Test
    @SuppressWarnings("unchecked")
    void throwsUnauthorizedWhenUserNotFound() {
        when(jdbcTemplate.query(
            contains("lower(btrim(email))"),
            any(RowMapper.class),
            eq("ghost@example.test")
        )).thenReturn(List.of());

        Authentication auth = new UsernamePasswordAuthenticationToken("ghost@example.test", "N/A", List.of());

        assertThatThrownBy(() -> resolver.resolve(auth))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> {
                AppException appEx = (AppException) ex;
                assertThat(appEx.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
                assertThat(appEx.getCode()).isEqualTo("UNAUTHORIZED");
            });
    }

    @Test
    void throwsUnauthorizedWhenAuthenticationIsNull() {
        assertThatThrownBy(() -> resolver.resolve(null))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> {
                AppException appEx = (AppException) ex;
                assertThat(appEx.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
                assertThat(appEx.getCode()).isEqualTo("UNAUTHORIZED");
            });

        verifyNoInteractions(jdbcTemplate);
    }

    @Test
    void throwsUnauthorizedWhenAuthenticationIsNotAuthenticated() {
        Authentication unauthenticated = new UsernamePasswordAuthenticationToken("user@example.test", "N/A");

        assertThatThrownBy(() -> resolver.resolve(unauthenticated))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> {
                AppException appEx = (AppException) ex;
                assertThat(appEx.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
                assertThat(appEx.getCode()).isEqualTo("UNAUTHORIZED");
            });

        verifyNoInteractions(jdbcTemplate);
    }
}
