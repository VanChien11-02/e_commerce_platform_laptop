package com.laptopstore.auth.service;

import com.laptopstore.auth.dto.request.LoginRequest;
import com.laptopstore.auth.dto.request.RegisterRequest;
import com.laptopstore.auth.dto.response.AuthResponse;
import com.laptopstore.user.api.UserAccountApi;
import com.laptopstore.user.dto.response.UserProfile;
import java.nio.charset.StandardCharsets;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Service
public class AuthService {
    private final UserAccountApi accounts;
    private final AuthenticationManager authentication;
    private final SessionService sessions;
    private final TokenService tokens;

    public AuthService(UserAccountApi accounts, AuthenticationManager authentication,
                       SessionService sessions, TokenService tokens) {
        this.accounts = accounts;
        this.authentication = authentication;
        this.sessions = sessions;
        this.tokens = tokens;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        return start(accounts.createCustomer(request.email(), request.password(), request.fullName(),
                request.phone(), request.address()));
    }

    @Transactional
    public AuthResponse login(LoginRequest request) {
        if (!StringUtils.hasText(request.email()) || request.password() == null
                || request.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new BadCredentialsException("Invalid credentials");
        }
        var auth = authentication.authenticate(
                UsernamePasswordAuthenticationToken.unauthenticated(request.email(), request.password()));
        return start((UserProfile) auth.getPrincipal());
    }

    private AuthResponse start(UserProfile profile) {
        return tokens.issue(profile, sessions.create(profile.id()));
    }
}
