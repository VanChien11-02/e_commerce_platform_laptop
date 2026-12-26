package com.laptopstore.security.principal;

import com.laptopstore.common.identity.CurrentUser;
import com.laptopstore.common.identity.CurrentUserProvider;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

@Component
public class SpringCurrentUserProvider implements CurrentUserProvider {
    @Override
    public CurrentUser require() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && auth.getPrincipal() instanceof CurrentUser user) {
            return user;
        }
        throw new AuthenticationCredentialsNotFoundException("Authentication required");
    }
}
