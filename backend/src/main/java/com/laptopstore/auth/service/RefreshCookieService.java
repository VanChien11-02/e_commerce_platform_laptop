package com.laptopstore.auth.service;

import com.laptopstore.auth.service.SessionService.IssuedSession;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Clock;
import java.time.Duration;
import org.springframework.stereotype.Service;
import org.springframework.web.util.WebUtils;

@Service
public class RefreshCookieService {
    private static final String NAME = "REFRESH_TOKEN";
    private final Clock clock;

    public RefreshCookieService(Clock clock) {
        this.clock = clock;
    }

    public String read(HttpServletRequest request) {
        var cookie = WebUtils.getCookie(request, NAME);
        return cookie == null ? null : cookie.getValue();
    }

    public void write(IssuedSession issued, HttpServletRequest request, HttpServletResponse response) {
        long remaining = Duration.between(clock.instant(), issued.expiresAt()).toSeconds();
        send(issued.refreshToken(), (int) Math.max(0, remaining), request, response);
    }

    public void clear(HttpServletRequest request, HttpServletResponse response) {
        send("", 0, request, response);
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
