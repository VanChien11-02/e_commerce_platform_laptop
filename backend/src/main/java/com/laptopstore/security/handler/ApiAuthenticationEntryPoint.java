package com.laptopstore.security.handler;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.laptopstore.common.exception.ApiError;
import com.laptopstore.security.exception.SecurityErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.authentication.CredentialsExpiredException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.jwt.JwtValidationException;
import org.springframework.security.web.AuthenticationEntryPoint;

public record ApiAuthenticationEntryPoint(ObjectMapper json) implements AuthenticationEntryPoint {
    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response, AuthenticationException failure)
            throws IOException {
        var code = code(failure);
        response.setStatus(code.status().value());
        response.setHeader("WWW-Authenticate", "Bearer");
        response.setContentType("application/json");
        json.writeValue(response.getOutputStream(), ApiError.of(code));
    }

    private SecurityErrorCode code(AuthenticationException failure) {
        if (failure instanceof CredentialsExpiredException) return SecurityErrorCode.SESSION_REVOKED;
        if (failure.getCause() instanceof JwtValidationException invalid
                && invalid.getErrors().stream().anyMatch(error -> "token_expired".equals(error.getErrorCode()))) {
            return SecurityErrorCode.TOKEN_EXPIRED;
        }
        return failure instanceof OAuth2AuthenticationException
                ? SecurityErrorCode.INVALID_TOKEN : SecurityErrorCode.UNAUTHENTICATED;
    }
}
