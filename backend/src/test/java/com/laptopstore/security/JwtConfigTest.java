package com.laptopstore.security;

import com.laptopstore.security.config.JwtConfig;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPairGenerator;
import java.time.Clock;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.security.oauth2.jwt.JwtDecoder;

import static org.assertj.core.api.Assertions.assertThat;

class JwtConfigTest {
    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withBean(Clock.class, Clock::systemUTC).withUserConfiguration(JwtConfig.class)
            .withPropertyValues("app.jwt.issuer=test", "app.jwt.audience=test");

    @Test
    void productionOrMixedProfilesRequireKeys() {
        for (String profile : new String[]{"prod", "dev,prod", ""}) {
            context.withPropertyValues("spring.profiles.active=" + profile)
                    .run(app -> assertThat(app.getStartupFailure()).hasRootCauseMessage("Missing JWT key pair"));
        }
    }

    @Test
    void acceptsMatchingPemOnly(@TempDir Path dir) throws Exception {
        var generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        var pair = generator.generateKeyPair();
        var privatePath = pem(dir, "PRIVATE", pair.getPrivate().getEncoded());
        var publicPath = pem(dir, "PUBLIC", generator.generateKeyPair().getPublic().getEncoded());
        var configured = context.withPropertyValues("spring.profiles.active=prod",
                "app.jwt.private-key-path=" + privatePath, "app.jwt.public-key-path=" + publicPath);
        configured.run(app -> assertThat(app.getStartupFailure()).hasRootCauseMessage("Invalid JWT key pair"));
        pem(dir, "PUBLIC", pair.getPublic().getEncoded());
        configured.run(app -> assertThat(app).hasSingleBean(JwtDecoder.class));
    }

    private Path pem(Path dir, String type, byte[] der) throws Exception {
        return Files.writeString(dir.resolve(type + ".pem"), "-----BEGIN " + type + " KEY-----\n"
                + Base64.getMimeEncoder().encodeToString(der) + "\n-----END " + type + " KEY-----\n");
    }
}
