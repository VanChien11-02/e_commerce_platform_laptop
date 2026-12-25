package com.laptopstore.security;

import com.laptopstore.user.api.UserAccountApi;
import org.springframework.context.annotation.Bean;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class AccountDetailsService implements UserDetailsService {
    private final UserAccountApi accounts;

    public AccountDetailsService(UserAccountApi accounts) {
        this.accounts = accounts;
    }

    @Override
    public UserDetails loadUserByUsername(String email) {
        var account = accounts.findLogin(email).orElseThrow(() -> new UsernameNotFoundException("Invalid credentials"));
        return User.withUsername(account.id().toString()).password(account.passwordHash())
                .disabled(!account.enabled()).authorities(java.util.List.of()).build();
    }

    @Bean
    AuthenticationManager loginManager(PasswordEncoder passwords) {
        var provider = new DaoAuthenticationProvider(this) {
            @Override
            protected Authentication createSuccessAuthentication(Object principal, Authentication request, UserDetails user) {
                // Recheck the exact hash BCrypt verified, before credentials are erased.
                var profile = accounts.lockForLogin(Long.valueOf(user.getUsername()), user.getPassword())
                        .orElseThrow(() -> new BadCredentialsException("Invalid credentials"));
                return UsernamePasswordAuthenticationToken.authenticated(profile, null, user.getAuthorities());
            }
        };
        provider.setPasswordEncoder(passwords);
        return new ProviderManager(provider);
    }
}
