package com.laptopstore.auth.service;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.laptopstore.auth.api.SessionValidationApi;
import com.laptopstore.auth.dto.response.AuthResponse;
import com.laptopstore.auth.entity.AuthSession;
import com.laptopstore.auth.entity.UsedRefreshToken;
import com.laptopstore.auth.repository.AuthSessionRepository;
import com.laptopstore.auth.repository.UsedRefreshTokenRepository;
import com.laptopstore.common.identity.CurrentUser;
import com.laptopstore.user.api.UserAccountApi;
import com.laptopstore.user.dto.response.UserProfile;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.authentication.CredentialsExpiredException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SessionService implements SessionValidationApi {
    public record IssuedSession(AuthResponse response, @JsonIgnore String refreshToken, Instant expiresAt) {
        @Override
        public String toString() {
            return "IssuedSession[redacted]";
        }
    }

    private final SecureRandom random = new SecureRandom();
    private final AuthSessionRepository sessions;
    private final UsedRefreshTokenRepository history;
    private final UserAccountApi accounts;
    private final TokenService tokens;
    private final Clock clock;

    public SessionService(AuthSessionRepository sessions, UsedRefreshTokenRepository history,
                          UserAccountApi accounts, TokenService tokens, Clock clock) {
        this.sessions = sessions;
        this.history = history;
        this.accounts = accounts;
        this.tokens = tokens;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public IssuedSession create(UserProfile profile) {
        var now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        var token = newToken();
        var session = sessions.save(new AuthSession(profile.id(), hash(token), now));
        return issue(profile, session, token, now);
    }

    @Transactional
    public Optional<IssuedSession> refresh(String token) {
        if (token == null || token.length() != 43) return Optional.empty();
        var hash = hash(token);
        var key = sessions.findByTokenHash(hash).orElse(null);
        if (key == null) return Optional.empty();

        var profile = accounts.lockForSession(key.getUserId()).orElse(null);
        if (profile == null) return Optional.empty();
        var session = sessions.findByIdForUpdate(key.getSid()).orElse(null);
        var now = clock.instant();
        if (session == null || !profile.id().equals(session.getUserId()) || session.getRevokedAt() != null
                || !session.getExpiresAt().isAfter(now)) {
            return Optional.empty();
        }
        if (!hash.equals(session.getRefreshTokenHash())) {
            // Re-read after the locks: another request may just have rotated this token.
            // Returning normally commits revocation before the controller emits 401.
            if (history.existsByTokenHashAndSessionId(hash, session.getId())) session.revoke(now);
            return Optional.empty();
        }
        if (tokens.lifetime(session, now) < 1) return Optional.empty();
        var next = newToken();
        history.save(new UsedRefreshToken(hash, session.getId()));
        session.rotate(hash(next));
        return Optional.of(issue(profile, session, next, now));
    }

    @Transactional
    public void logout(String token) {
        if (token == null || token.length() != 43) return;
        sessions.findByTokenHash(hash(token)).ifPresent(key -> revoke(key.getUserId(), key.getSid()));
    }

    @Transactional
    public void revokeSession(UUID sid) {
        sessions.findOwner(sid).ifPresent(userId -> revoke(userId, sid));
    }

    private void revoke(Long userId, UUID sid) {
        accounts.lockForSession(userId);
        sessions.findByIdForUpdate(sid).ifPresent(session -> session.revoke(clock.instant()));
    }

    @Transactional
    public void revokeForUser(Long userId) {
        accounts.lockForSession(userId);
        sessions.revokeForUser(userId, clock.instant());
    }

    @Scheduled(initialDelayString = "PT1M", fixedDelayString = "PT30M")
    @Transactional
    public void removeExpiredHistory() {
        history.deleteExpired(clock.instant());
    }

    private IssuedSession issue(UserProfile profile, AuthSession session, String token, Instant now) {
        return new IssuedSession(tokens.issue(profile, session, now), token, session.getExpiresAt());
    }

    private String newToken() {
        byte[] secret = new byte[32];
        random.nextBytes(secret);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(secret);
    }

    private String hash(String token) {
        try {
            var bytes = token.getBytes(StandardCharsets.US_ASCII);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    @Override
    public CurrentUser requireValid(UUID sid, Long userId) {
        var role = sessions.findActiveRole(sid, userId, clock.instant())
                .orElseThrow(() -> new CredentialsExpiredException("Invalid session"));
        return new CurrentUser(userId, role, sid);
    }
}
