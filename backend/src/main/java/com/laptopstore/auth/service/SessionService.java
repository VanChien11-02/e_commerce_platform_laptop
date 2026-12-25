package com.laptopstore.auth.service;

import com.laptopstore.auth.api.SessionValidationApi;
import com.laptopstore.auth.entity.AuthSession;
import com.laptopstore.auth.repository.AuthSessionRepository;
import com.laptopstore.common.identity.CurrentUser;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.HexFormat;
import java.util.UUID;
import org.springframework.security.authentication.CredentialsExpiredException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SessionService implements SessionValidationApi {
    private final SecureRandom random = new SecureRandom();
    private final AuthSessionRepository sessions;
    private final Clock clock;

    public SessionService(AuthSessionRepository sessions, Clock clock) {
        this.sessions = sessions;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public AuthSession create(Long userId) {
        byte[] secret = new byte[32];
        random.nextBytes(secret);
        try {
            var hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(secret));
            return sessions.save(new AuthSession(userId, hash, clock.instant()));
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
