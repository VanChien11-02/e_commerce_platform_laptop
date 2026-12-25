package com.laptopstore.auth.service;

import com.laptopstore.auth.dto.response.AuthResponse;
import com.laptopstore.auth.entity.AuthSession;
import com.laptopstore.auth.config.JwtProperties;
import com.laptopstore.user.dto.response.UserProfile;
import java.time.Clock;
import java.util.List;
import org.springframework.security.authentication.CredentialsExpiredException;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

@Service
public class TokenService {
    private final JwtEncoder encoder;
    private final JwtProperties settings;
    private final Clock clock;

    public TokenService(JwtEncoder encoder, JwtProperties settings, Clock clock) {
        this.encoder = encoder;
        this.settings = settings;
        this.clock = clock;
    }

    public AuthResponse issue(UserProfile profile, AuthSession session) {
        var now = clock.instant();
        long seconds = Math.min(900, session.getExpiresAt().getEpochSecond() - now.getEpochSecond());
        if (seconds <= 0) throw new CredentialsExpiredException("Expired session");
        var claims = JwtClaimsSet.builder().issuer(settings.issuer()).audience(List.of(settings.audience()))
                .subject(profile.id().toString()).claim("sid", session.getId().toString())
                .issuedAt(now).expiresAt(now.plusSeconds(seconds)).build();
        var header = JwsHeader.with(SignatureAlgorithm.RS256).build();
        var token = encoder.encode(JwtEncoderParameters.from(header, claims));
        return new AuthResponse(token.getTokenValue(), "Bearer", seconds, profile);
    }
}
