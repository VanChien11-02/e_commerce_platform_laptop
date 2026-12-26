package com.laptopstore.auth.service;

import com.laptopstore.auth.service.SessionService.IssuedSession;
import com.laptopstore.common.web.SignOutCookies;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Clock;
import java.time.Duration;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.stereotype.Service;
import org.springframework.web.util.WebUtils;

@Service
public class RefreshCookieService implements SignOutCookies {
    private static final String NAME = "REFRESH_TOKEN";
    private final Clock clock;
    private final CsrfTokenRepository csrf;

    public RefreshCookieService(Clock clock, CsrfTokenRepository csrf) {
        this.clock = clock;
        this.csrf = csrf;
    }

    public String read(HttpServletRequest request) {
        var cookie = WebUtils.getCookie(request, NAME);
        return cookie == null ? null : cookie.getValue();
    }

    public void write(IssuedSession issued, HttpServletRequest request, HttpServletResponse response) {
        long remaining = Duration.between(clock.instant(), issued.expiresAt()).toSeconds();
        send(issued.refreshToken(), (int) Math.max(0, remaining), request, response);
    }

    public void rotateCsrf(HttpServletRequest request, HttpServletResponse response) {
        csrf.saveToken(csrf.generateToken(request), request, response);
    }

    @Override
    public void clearAndRotateCsrf(HttpServletRequest request, HttpServletResponse response) {
        send("", 0, request, response);
        rotateCsrf(request, response);
    }

    private void send(String token, int seconds, HttpServletRequest request, HttpServletResponse response) {
        var cookie = new Cookie(NAME, token);
        cookie.setHttpOnly(true);
        cookie.setSecure(request.isSecure());
        cookie.setAttribute("SameSite", "Strict");
        cookie.setPath("/api/v1/auth");
        cookie.setMaxAge(seconds);
        response.addCookie(cookie);
    }
}
