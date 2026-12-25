package com.laptopstore.auth.controller;

import com.laptopstore.auth.dto.request.LoginRequest;
import com.laptopstore.auth.dto.request.RegisterRequest;
import com.laptopstore.auth.dto.response.AuthResponse;
import com.laptopstore.auth.service.AuthService;
import com.laptopstore.auth.service.RefreshCookieService;
import com.laptopstore.auth.service.SessionService;
import com.laptopstore.auth.service.SessionService.IssuedSession;
import com.laptopstore.common.exception.ApiError;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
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
    private final SessionService sessions;
    private final RefreshCookieService cookies;
    private final CsrfTokenRepository csrf;

    public AuthController(AuthService auth, SessionService sessions, RefreshCookieService cookies,
                          CsrfTokenRepository csrf) {
        this.auth = auth;
        this.sessions = sessions;
        this.cookies = cookies;
        this.csrf = csrf;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public AuthResponse register(@RequestBody RegisterRequest body, HttpServletRequest request, HttpServletResponse response) {
        return signedIn(auth.register(body), request, response);
    }

    @PostMapping("/login")
    public AuthResponse login(@RequestBody LoginRequest body, HttpServletRequest request, HttpServletResponse response) {
        return signedIn(auth.login(body), request, response);
    }

    private AuthResponse signedIn(IssuedSession issued, HttpServletRequest request, HttpServletResponse response) {
        cookies.write(issued, request, response);
        csrf.saveToken(csrf.generateToken(request), request, response);
        return issued.response();
    }

    @PostMapping("/refresh")
    public ResponseEntity<?> refresh(HttpServletRequest request, HttpServletResponse response) {
        var issued = sessions.refresh(cookies.read(request));
        if (issued.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(
                    new ApiError(401, "INVALID_REFRESH_TOKEN", "Phiên đăng nhập không hợp lệ.", Map.of()));
        }
        cookies.write(issued.get(), request, response);
        return ResponseEntity.ok(issued.get().response());
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(HttpServletRequest request, HttpServletResponse response) {
        sessions.logout(cookies.read(request));
        cookies.clear(request, response);
        csrf.saveToken(csrf.generateToken(request), request, response);
    }

    @ExceptionHandler({BadCredentialsException.class, DisabledException.class})
    @ResponseStatus(HttpStatus.UNAUTHORIZED)
    public ApiError invalidCredentials() {
        return new ApiError(401, "INVALID_CREDENTIALS", "Email hoặc mật khẩu không đúng.", Map.of());
    }
}
