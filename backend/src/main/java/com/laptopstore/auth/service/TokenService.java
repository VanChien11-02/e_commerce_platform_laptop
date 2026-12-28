package com.laptopstore.auth.service;

import com.laptopstore.auth.dto.response.AuthResponse;
import com.laptopstore.auth.entity.AuthSession;
import com.laptopstore.auth.config.JwtProperties;
import com.laptopstore.user.dto.response.UserProfile;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.springframework.security.authentication.CredentialsExpiredException;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

@Service
public class TokenService {
    private static final long ACCESS_TTL_SECONDS = 900;
    private final JwtEncoder encoder;
    private final JwtProperties settings;

    public TokenService(JwtEncoder encoder, JwtProperties settings) {
        this.encoder = encoder;
        this.settings = settings;
    }

    // JWT NumericDate has whole-second precision. Never round the session limit up.
    long lifetime(AuthSession session, Instant now) {
        var limit = session.getExpiresAt().truncatedTo(ChronoUnit.SECONDS);
        return Math.min(ACCESS_TTL_SECONDS, Duration.between(now, limit).toSeconds());
    }

    public AuthResponse issue(UserProfile profile, AuthSession session, Instant now) {
        long seconds = lifetime(session, now);
        if (seconds <= 0) throw new CredentialsExpiredException("Expired session");
        var expires = now.plusSeconds(ACCESS_TTL_SECONDS);
        if (session.getExpiresAt().isBefore(expires)) expires = session.getExpiresAt();
        var claims = JwtClaimsSet.builder().issuer(settings.issuer()).audience(List.of(settings.audience()))
                .id(UUID.randomUUID().toString()).subject(profile.id().toString()).claim("sid", session.getId().toString())
                .issuedAt(now).expiresAt(expires.truncatedTo(ChronoUnit.SECONDS)).build();
        var header = JwsHeader.with(SignatureAlgorithm.RS256).build();
        var token = encoder.encode(JwtEncoderParameters.from(header, claims));
        return new AuthResponse(token.getTokenValue(), "Bearer", seconds, profile);
    }
}
