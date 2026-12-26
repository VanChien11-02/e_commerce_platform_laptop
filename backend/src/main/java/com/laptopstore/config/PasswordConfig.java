package com.laptopstore.config;

import com.laptopstore.common.identity.PasswordPolicy;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration
public class PasswordConfig {
    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        var bcrypt = new BCryptPasswordEncoder(10);
        return new PasswordEncoder() {
            @Override
            public String encode(CharSequence rawPassword) {
                return bcrypt.encode(PasswordPolicy.trim(rawPassword.toString()));
            }

            @Override
            public boolean matches(CharSequence rawPassword, String hash) {
                if (rawPassword == null) return false;
                var raw = rawPassword.toString();
                var trimmed = PasswordPolicy.trim(raw);
                if (!PasswordPolicy.fitsBCrypt(trimmed)) return false;
                if (bcrypt.matches(trimmed, hash)) return true;
                // Legacy hashes may include outer spaces. Never compare a truncated input.
                return !trimmed.equals(raw) && PasswordPolicy.fitsBCrypt(raw) && bcrypt.matches(raw, hash);
            }
        };
    }
}
