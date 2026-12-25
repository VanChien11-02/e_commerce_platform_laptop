package com.laptopstore.security.handler;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.laptopstore.common.exception.ApiError;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Map;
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
        response.setStatus(401);
        response.setHeader("WWW-Authenticate", "Bearer");
        response.setContentType("application/json");
        json.writeValue(response.getOutputStream(), new ApiError(401, code, "Cần đăng nhập lại.", Map.of()));
    }

    private String code(AuthenticationException failure) {
        if (failure instanceof CredentialsExpiredException) return "SESSION_REVOKED";
        if (failure.getCause() instanceof JwtValidationException invalid
                && invalid.getErrors().stream().anyMatch(error -> "token_expired".equals(error.getErrorCode()))) {
            return "TOKEN_EXPIRED";
        }
        return failure instanceof OAuth2AuthenticationException ? "INVALID_TOKEN" : "UNAUTHENTICATED";
    }
}
