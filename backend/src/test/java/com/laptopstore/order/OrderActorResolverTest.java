package com.laptopstore.order;

import com.laptopstore.common.AppException;
import com.laptopstore.order.repository.OrderActor;
import com.laptopstore.order.repository.OrderActorResolver;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderActorResolverTest {

    public record FakeCurrentUser(Long userId, String role, UUID sessionId) {
    }

    @Mock
    private JdbcTemplate jdbcTemplate;

    private OrderActorResolver resolver;

    @BeforeEach
    void setUp() {
        resolver = new OrderActorResolver(jdbcTemplate);
    }

    @Test
    void rejectsNullAndAnonymousAuthentication() {
        assertThatThrownBy(() -> resolver.resolve(null))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> assertThat(((AppException) ex).getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED));

        AnonymousAuthenticationToken anon = new AnonymousAuthenticationToken(
            "k", "anonymousUser", List.of(new SimpleGrantedAuthority("ROLE_ANONYMOUS"))
        );
        assertThatThrownBy(() -> resolver.resolve(anon))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> assertThat(((AppException) ex).getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED));
    }

    @Test
    @SuppressWarnings("unchecked")
    void resolvesByEmailAndSupportsNumericIdAndCustomPrincipalUserId() {
        OrderActor customer = new OrderActor(10L, "buyer@test.vn", "Khách A", "CUSTOMER", true);
        when(jdbcTemplate.query(contains("email"), any(RowMapper.class), eq("buyer@test.vn")))
            .thenReturn(List.of(customer));

        var emailAuth = UsernamePasswordAuthenticationToken.authenticated(
            "  BUYER@TEST.VN ", null, List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
        );
        assertThat(resolver.resolve(emailAuth)).isEqualTo(customer);

        when(jdbcTemplate.query(contains("WHERE id = ?"), any(RowMapper.class), eq(10L)))
            .thenReturn(List.of(customer));
        var currentUserAuth = UsernamePasswordAuthenticationToken.authenticated(
            new FakeCurrentUser(10L, "CUSTOMER", UUID.randomUUID()),
            null,
            List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
        );
        assertThat(resolver.resolve(currentUserAuth)).isEqualTo(customer);
    }

    @Test
    @SuppressWarnings("unchecked")
    void blocksInactiveUserAndNonAdminOnRequireAdmin() {
        OrderActor inactive = new OrderActor(12L, "locked@test.vn", "Bị khóa", "CUSTOMER", false);
        when(jdbcTemplate.query(contains("email"), any(RowMapper.class), eq("locked@test.vn")))
            .thenReturn(List.of(inactive));
        var lockedAuth = UsernamePasswordAuthenticationToken.authenticated(
            "locked@test.vn", null, List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
        );
        assertThatThrownBy(() -> resolver.resolve(lockedAuth))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> {
                AppException app = (AppException) ex;
                assertThat(app.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                assertThat(app.getCode()).isEqualTo("ACCOUNT_DISABLED");
            });

        OrderActor activeCustomer = new OrderActor(10L, "buyer@test.vn", "Khách A", "CUSTOMER", true);
        when(jdbcTemplate.query(contains("email"), any(RowMapper.class), eq("buyer@test.vn")))
            .thenReturn(List.of(activeCustomer));
        var customerAuth = UsernamePasswordAuthenticationToken.authenticated(
            "buyer@test.vn", null, List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
        );
        assertThatThrownBy(() -> resolver.requireAdmin(customerAuth))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> assertThat(((AppException) ex).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
    }
}
