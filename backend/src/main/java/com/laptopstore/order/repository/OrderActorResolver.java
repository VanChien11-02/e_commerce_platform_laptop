package com.laptopstore.order.repository;

import com.laptopstore.common.identity.CurrentUser;
import com.laptopstore.common.identity.CurrentUserProvider;
import com.laptopstore.user.api.UserAccountApi;
import com.laptopstore.user.dto.response.UserProfile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.CredentialsExpiredException;
import org.springframework.stereotype.Component;

@Component
public class OrderActorResolver {

    private final CurrentUserProvider currentUserProvider;
    private final UserAccountApi userAccountApi;

    public OrderActorResolver(CurrentUserProvider currentUserProvider, UserAccountApi userAccountApi) {
        this.currentUserProvider = currentUserProvider;
        this.userAccountApi = userAccountApi;
    }

    public OrderActor resolve() {
        CurrentUser current = currentUserProvider.require();
        UserProfile profile = userAccountApi.activeProfile(current.userId())
            .orElseThrow(() -> new CredentialsExpiredException("Inactive account"));
        return new OrderActor(
            current.userId(),
            profile.email(),
            profile.fullName(),
            current.role()
        );
    }

    public OrderActor requireAdmin() {
        OrderActor actor = resolve();
        if (!actor.isAdmin()) {
            throw new AccessDeniedException("Admin role required");
        }
        return actor;
    }
}
