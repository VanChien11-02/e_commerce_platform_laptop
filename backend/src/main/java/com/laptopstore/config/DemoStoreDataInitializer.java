package com.laptopstore.config;

import java.util.Arrays;
import java.util.Set;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Component
@Order(20)
@Profile("dev & demo & !prod & !production")
public record DemoStoreDataInitializer(
    Environment environment,
    DemoStoreDataService demoStoreDataService
) implements CommandLineRunner {

    @Override
    public void run(String... args) {
        if (!Set.copyOf(Arrays.asList(environment.getActiveProfiles())).equals(Set.of("dev", "demo"))) {
            throw new IllegalStateException("Demo store data requires only dev,demo");
        }
        demoStoreDataService.seedInitialInventoryAndVoucher();
    }
}
