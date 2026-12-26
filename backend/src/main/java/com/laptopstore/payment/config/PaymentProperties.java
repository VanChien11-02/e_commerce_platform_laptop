package com.laptopstore.payment.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.payment")
public record PaymentProperties(
    String bankName,
    String accountNumber,
    String receivingAccount,
    String accountHolder,
    String supportPhone,
    Scheduler scheduler
) {
    public PaymentProperties {
        if (scheduler == null) {
            scheduler = new Scheduler(true, 60_000L);
        }
    }

    public record Scheduler(
        boolean enabled,
        long fixedDelayMs
    ) {}
}
