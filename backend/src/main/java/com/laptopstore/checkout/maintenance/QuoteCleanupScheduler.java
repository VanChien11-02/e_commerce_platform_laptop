package com.laptopstore.checkout.maintenance;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(prefix="app.checkout.cleanup",name="enabled",havingValue="true",matchIfMissing=true)
public class QuoteCleanupScheduler {
    private static final Logger log=LoggerFactory.getLogger(QuoteCleanupScheduler.class);
    private final QuoteMaintenanceService service;
    public QuoteCleanupScheduler(QuoteMaintenanceService service){this.service=service;}
    @Scheduled(fixedDelayString="${app.checkout.cleanup.fixed-delay-ms:3600000}",initialDelayString="${app.checkout.cleanup.fixed-delay-ms:3600000}")
    public void sweep(){
        try {
            var result=service.run(false);
            log.info("Checkout quote cleanup: deleted={}, remainingEligible={}, cutoff={}",result.deleted(),result.eligibleAfter(),result.cutoff());
        } catch(RuntimeException failure) {
            // Do not log SQL errors/payloads or credentials; the next scheduled batch can retry.
            log.warn("Checkout quote cleanup failed; a future scheduled batch will retry.");
        }
    }
}
