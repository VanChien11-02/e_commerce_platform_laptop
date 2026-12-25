package com.laptopstore.config;

import com.laptopstore.user.service.DemoAccountService;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Set;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Component
@Profile("demo")
public record DemoAccountInitializer(Environment environment, DemoAccountService accounts) implements CommandLineRunner {
    @Override
    public void run(String... args) {
        if (!Set.copyOf(Arrays.asList(environment.getActiveProfiles())).equals(Set.of("dev", "demo"))) {
            throw new IllegalStateException("Demo accounts require only dev,demo");
        }
        var a = password("DEMO_CUSTOMER_A_PASSWORD");
        var b = password("DEMO_CUSTOMER_B_PASSWORD");
        var admin = password("DEMO_ADMIN_PASSWORD");
        if (a.equals(b) || a.equals(admin) || b.equals(admin)) {
            throw new IllegalStateException("Demo passwords must be distinct");
        }
        accounts.seed(a, b, admin);
    }

    private String password(String key) {
        String value = environment.getRequiredProperty(key);
        if (!StringUtils.hasText(value) || value.codePointCount(0, value.length()) < 12
                || value.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalStateException("Invalid demo password setting " + key);
        }
        return value;
    }
}
