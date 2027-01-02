package com.laptopstore.payment.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;

@ConfigurationProperties(prefix = "app.payment")
public record PaymentProperties(
    String bankName,
    String accountNumber,
    String receivingAccount,
    String accountHolder,
    String supportPhone,
    String vietqrBankBin,
    String vietqrTemplate,
    Scheduler scheduler
) {
    @ConstructorBinding
    public PaymentProperties {
        if (vietqrBankBin != null) {
            vietqrBankBin = vietqrBankBin.trim();
        }
        if (vietqrTemplate == null || vietqrTemplate.isBlank()) {
            vietqrTemplate = "compact2";
        } else {
            vietqrTemplate = vietqrTemplate.trim();
        }
        if (scheduler == null) {
            scheduler = new Scheduler(true, 60_000L);
        }
    }

    /** Backwards-compatible constructor for existing unit tests. */
    public PaymentProperties(
        String bankName,
        String accountNumber,
        String receivingAccount,
        String accountHolder,
        String supportPhone,
        Scheduler scheduler
    ) {
        this(bankName, accountNumber, receivingAccount, accountHolder, supportPhone, "", "compact2", scheduler);
    }

    public record Scheduler(
        boolean enabled,
        long fixedDelayMs
    ) {}
}
