package com.laptopstore.auth.config;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@ConfigurationProperties("app.jwt")
@Validated
public record JwtProperties(@NotBlank String issuer, @NotBlank String audience,
                            String privateKeyPath, String publicKeyPath) {
}
