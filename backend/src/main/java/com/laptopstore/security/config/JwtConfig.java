package com.laptopstore.security.config;

import com.laptopstore.auth.config.JwtProperties;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.security.interfaces.RSAPublicKey;
import java.time.Clock;
import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.security.converter.RsaKeyConverters;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.util.StringUtils;

@Configuration
@EnableConfigurationProperties(JwtProperties.class)
public class JwtConfig {
    @Bean
    KeyPair signingKeys(JwtProperties settings, Environment environment) throws Exception {
        boolean privateKey = StringUtils.hasText(settings.privateKeyPath());
        boolean publicKey = StringUtils.hasText(settings.publicKeyPath());
        var profiles = Set.copyOf(Arrays.asList(environment.getActiveProfiles()));
        boolean local = profiles.equals(Set.of("dev")) || profiles.equals(Set.of("dev", "demo"))
                || profiles.equals(Set.of("it")) || profiles.equals(Set.of("test"));
        if (!privateKey && !publicKey && local) {
            var generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        }
        if (!privateKey || !publicKey) throw new IllegalStateException("Missing JWT key pair");
        try (var signing = Files.newInputStream(Path.of(settings.privateKeyPath()));
             var verifying = Files.newInputStream(Path.of(settings.publicKeyPath()))) {
            var secret = RsaKeyConverters.pkcs8().convert(signing);
            var key = RsaKeyConverters.x509().convert(verifying);
            var check = Signature.getInstance("SHA256withRSA");
            check.initSign(secret);
            check.update((byte) 1);
            var signature = check.sign();
            check.initVerify(key);
            check.update((byte) 1);
            if (key.getModulus().bitLength() < 2048 || !check.verify(signature)) {
                throw new IllegalStateException("Invalid JWT key pair");
            }
            return new KeyPair(key, secret);
        }
    }

    @Bean
    JwtEncoder encoder(KeyPair keys) {
        var rsa = new RSAKey.Builder((RSAPublicKey) keys.getPublic()).privateKey(keys.getPrivate()).build();
        return new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(rsa)));
    }

    @Bean
    JwtDecoder decoder(KeyPair keys, JwtProperties settings, Clock clock) {
        var decoder = NimbusJwtDecoder.withPublicKey((RSAPublicKey) keys.getPublic())
                .signatureAlgorithm(SignatureAlgorithm.RS256).build();
        decoder.setJwtValidator(jwt -> validate(jwt, settings, clock));
        return decoder;
    }

    private OAuth2TokenValidatorResult validate(Jwt jwt, JwtProperties settings, Clock clock) {
        var now = clock.instant();
        var issued = jwt.getIssuedAt();
        var expiry = jwt.getExpiresAt();
        if (!settings.issuer().equals(jwt.getClaimAsString("iss")) || jwt.getAudience() == null
                || !jwt.getAudience().contains(settings.audience()) || !validIds(jwt)
                || issued == null || issued.isAfter(now) || expiry == null || !expiry.isAfter(issued)
                || (jwt.getNotBefore() != null && jwt.getNotBefore().isAfter(now))) {
            return OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token"));
        }
        if (!expiry.isAfter(now)) return OAuth2TokenValidatorResult.failure(new OAuth2Error("token_expired"));
        return OAuth2TokenValidatorResult.success();
    }

    private boolean validIds(Jwt jwt) {
        String subject = jwt.getSubject();
        if (subject == null || !(jwt.getClaim("sid") instanceof String sid)) return false;
        try {
            long id = Long.parseLong(subject);
            return id > 0 && Long.toString(id).equals(subject) && UUID.fromString(sid).toString().equalsIgnoreCase(sid);
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }
}
