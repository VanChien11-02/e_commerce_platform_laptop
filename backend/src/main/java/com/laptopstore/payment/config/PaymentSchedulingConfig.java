package com.laptopstore.payment.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableConfigurationProperties(PaymentProperties.class)
public class PaymentSchedulingConfig {

    @Configuration
    @ConditionalOnProperty(
        prefix = "app.payment.scheduler",
        name = "enabled",
        havingValue = "true",
        matchIfMissing = true
    )
    @EnableScheduling
    static class SchedulingEnabledConfig {}
}
