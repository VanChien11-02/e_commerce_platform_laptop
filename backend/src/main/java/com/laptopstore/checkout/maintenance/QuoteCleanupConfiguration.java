package com.laptopstore.checkout.maintenance;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration(proxyBeanMethods=false)
public class QuoteCleanupConfiguration {
    @Bean QuoteCleanupSettings quoteCleanupSettings(Environment env) {return QuoteCleanupSettings.from(env);}
    @Configuration(proxyBeanMethods=false)
    @ConditionalOnProperty(prefix="app.checkout.cleanup",name="enabled",havingValue="true",matchIfMissing=true)
    @EnableScheduling
    static class SchedulingEnabledConfig {}
}
