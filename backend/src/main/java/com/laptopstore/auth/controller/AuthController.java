package com.laptopstore.auth.controller;

import com.laptopstore.auth.dto.request.LoginRequest;
import com.laptopstore.auth.dto.request.RegisterRequest;
import com.laptopstore.auth.dto.response.AuthResponse;
import com.laptopstore.auth.service.AuthService;
import com.laptopstore.common.exception.ApiError;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {
    private final AuthService auth;
    private final CsrfTokenRepository csrf;

    public AuthController(AuthService auth, CsrfTokenRepository csrf) {
        this.auth = auth;
        this.csrf = csrf;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public AuthResponse register(@RequestBody RegisterRequest body, HttpServletRequest request, HttpServletResponse response) {
        var result = auth.register(body);
        csrf.saveToken(csrf.generateToken(request), request, response);
        return result;
    }

    @PostMapping("/login")
    public AuthResponse login(@RequestBody LoginRequest body, HttpServletRequest request, HttpServletResponse response) {
        var result = auth.login(body);
        csrf.saveToken(csrf.generateToken(request), request, response);
        return result;
    }

    @ExceptionHandler({BadCredentialsException.class, DisabledException.class})
    @ResponseStatus(HttpStatus.UNAUTHORIZED)
    public ApiError invalidCredentials() {
        return new ApiError(401, "INVALID_CREDENTIALS", "Email hoặc mật khẩu không đúng.", Map.of());
    }
}
