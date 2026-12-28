package com.laptopstore.payment;

import com.laptopstore.common.identity.CurrentUser;
import com.laptopstore.common.identity.CurrentUserProvider;
import com.laptopstore.payment.repository.PaymentActor;
import com.laptopstore.payment.repository.PaymentActorResolver;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentActorResolverTest {

    @Mock
    private CurrentUserProvider currentUserProvider;

    private PaymentActorResolver resolver;

    @BeforeEach
    void setUp() {
        resolver = new PaymentActorResolver(currentUserProvider);
    }

    @Test
    void resolvesAdminFromCurrentUserProvider() {
        when(currentUserProvider.require()).thenReturn(new CurrentUser(1L, "ADMIN", UUID.randomUUID()));

        PaymentActor actual = resolver.requireCurrentActor();

        assertThat(actual).isEqualTo(new PaymentActor(1L, "ADMIN"));
        assertThat(actual.isAdmin()).isTrue();
    }

    @Test
    void resolvesCustomerFromCurrentUserProvider() {
        when(currentUserProvider.require()).thenReturn(new CurrentUser(42L, "CUSTOMER", UUID.randomUUID()));

        PaymentActor actual = resolver.requireCurrentActor();

        assertThat(actual).isEqualTo(new PaymentActor(42L, "CUSTOMER"));
        assertThat(actual.isAdmin()).isFalse();
    }

    @Test
    void propagatesAuthenticationErrorWhenUnauthenticated() {
        when(currentUserProvider.require())
            .thenThrow(new AuthenticationCredentialsNotFoundException("Authentication required"));

        assertThatThrownBy(() -> resolver.requireCurrentActor())
            .isInstanceOf(AuthenticationCredentialsNotFoundException.class);
    }
}
