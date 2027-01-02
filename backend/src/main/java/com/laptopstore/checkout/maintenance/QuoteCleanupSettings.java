package com.laptopstore.checkout.maintenance;

import org.springframework.core.env.Environment;

public record QuoteCleanupSettings(boolean enabled, int retentionHours, int batchSize, long fixedDelayMs) {
    public QuoteCleanupSettings {
        if (retentionHours<1 || retentionHours>720 || batchSize<1 || batchSize>1000 || fixedDelayMs<60_000 || fixedDelayMs>86_400_000)
            throw new IllegalStateException("Cấu hình dọn checkout quote không hợp lệ.");
    }
    public static QuoteCleanupSettings from(Environment env) {
        String prefix="app.checkout.cleanup.";
        return new QuoteCleanupSettings(env.getProperty(prefix+"enabled",Boolean.class,true),env.getProperty(prefix+"retention-hours",Integer.class,24),
            env.getProperty(prefix+"batch-size",Integer.class,200),env.getProperty(prefix+"fixed-delay-ms",Long.class,3_600_000L));
    }
}
