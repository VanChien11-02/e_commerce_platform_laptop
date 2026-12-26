package com.laptopstore.security.jwt;

import com.laptopstore.auth.api.SessionValidationApi;
import java.util.List;
import java.util.UUID;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

public record SessionAuthenticationConverter(SessionValidationApi sessions)
        implements Converter<Jwt, AbstractAuthenticationToken> {
    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        var current = sessions.requireValid(UUID.fromString(jwt.getClaimAsString("sid")), Long.valueOf(jwt.getSubject()));
        var role = new SimpleGrantedAuthority("ROLE_" + current.role());
        return UsernamePasswordAuthenticationToken.authenticated(current, null, List.of(role));
    }
}
