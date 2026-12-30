package com.laptopstore.order;

import com.laptopstore.common.identity.CurrentUser;
import com.laptopstore.common.identity.CurrentUserProvider;
import com.laptopstore.order.repository.OrderActor;
import com.laptopstore.order.repository.OrderActorResolver;
import com.laptopstore.user.api.UserAccountApi;
import com.laptopstore.user.dto.response.UserProfile;
import com.laptopstore.user.entity.UserRole;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.authentication.CredentialsExpiredException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderActorResolverTest {

    private static final Instant CREATED = Instant.parse("2026-12-26T00:00:00Z");

    @Mock
    private CurrentUserProvider currentUserProvider;

    @Mock
    private UserAccountApi userAccountApi;

    private OrderActorResolver resolver;

    @BeforeEach
    void setUp() {
        resolver = new OrderActorResolver(currentUserProvider, userAccountApi);
    }

    @Test
    void propagatesUnauthenticatedWhenCurrentUserMissing() {
        when(currentUserProvider.require()).thenThrow(new AuthenticationCredentialsNotFoundException("Authentication required"));

        assertThatThrownBy(() -> resolver.resolve())
            .isInstanceOf(AuthenticationCredentialsNotFoundException.class);
        verifyNoInteractions(userAccountApi);
    }

    @Test
    void resolvesActiveCustomerAndAdminFromCurrentUserProviderAndActiveProfile() {
        CurrentUser currentCustomer = new CurrentUser(10L, "CUSTOMER", UUID.randomUUID());
        UserProfile customerProfile = new UserProfile(
            10L, "buyer@test.vn", "Khách A", "0901234567", "TP.HCM", UserRole.CUSTOMER, CREATED
        );
        when(currentUserProvider.require()).thenReturn(currentCustomer);
        when(userAccountApi.activeProfile(10L)).thenReturn(Optional.of(customerProfile));

        OrderActor actor = resolver.resolve();
        assertThat(actor).isEqualTo(new OrderActor(10L, "buyer@test.vn", "Khách A", "CUSTOMER"));
        assertThat(actor.isAdmin()).isFalse();

        CurrentUser currentAdmin = new CurrentUser(99L, "ADMIN", UUID.randomUUID());
        UserProfile adminProfile = new UserProfile(
            99L, "admin@test.vn", "Admin", "0909999999", null, UserRole.ADMIN, CREATED
        );
        when(currentUserProvider.require()).thenReturn(currentAdmin);
        when(userAccountApi.activeProfile(99L)).thenReturn(Optional.of(adminProfile));

        OrderActor admin = resolver.requireAdmin();
        assertThat(admin).isEqualTo(new OrderActor(99L, "admin@test.vn", "Admin", "ADMIN"));
        assertThat(admin.isAdmin()).isTrue();
    }

    @Test
    void rejectsInactiveAccountAndNonAdminOnRequireAdmin() {
        CurrentUser softDeleted = new CurrentUser(12L, "CUSTOMER", UUID.randomUUID());
        when(currentUserProvider.require()).thenReturn(softDeleted);
        when(userAccountApi.activeProfile(12L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> resolver.resolve())
            .isInstanceOf(CredentialsExpiredException.class);

        CurrentUser activeCustomer = new CurrentUser(10L, "CUSTOMER", UUID.randomUUID());
        UserProfile customerProfile = new UserProfile(
            10L, "buyer@test.vn", "Khách A", "0901234567", null, UserRole.CUSTOMER, CREATED
        );
        when(currentUserProvider.require()).thenReturn(activeCustomer);
        when(userAccountApi.activeProfile(10L)).thenReturn(Optional.of(customerProfile));

        assertThatThrownBy(() -> resolver.requireAdmin())
            .isInstanceOf(AccessDeniedException.class);
    }
}
