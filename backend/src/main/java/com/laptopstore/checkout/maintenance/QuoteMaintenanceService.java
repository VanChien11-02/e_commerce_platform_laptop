package com.laptopstore.checkout.maintenance;

import com.laptopstore.checkout.delivery.DeliveryPolicy;
import com.laptopstore.checkout.delivery.DeliveryTariffs;
import com.laptopstore.checkout.repository.CheckoutQuoteRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class QuoteMaintenanceService {
    public record Run(boolean dryRun, Instant scannedAt, Instant cutoff, long eligibleBefore, int deleted, long eligibleAfter) {}
    public record Status(QuoteCleanupSettings cleanup, Instant asOf, Instant cutoff, long eligible, Run lastRun, String policyVersion, DeliveryTariffs tariffs) {}
    private final CheckoutQuoteRepository quotes;
    private final QuoteCleanupSettings settings;
    private final DeliveryPolicy delivery;
    private final TransactionTemplate write, read;
    private final AtomicReference<Run> lastRun=new AtomicReference<>();
    public QuoteMaintenanceService(CheckoutQuoteRepository quotes, QuoteCleanupSettings settings, DeliveryPolicy delivery, PlatformTransactionManager transactions) {
        this.quotes=quotes;this.settings=settings;this.delivery=delivery;
        write=transaction(transactions,false);read=transaction(transactions,true);
    }
    private static TransactionTemplate transaction(PlatformTransactionManager manager, boolean readOnly) {
        var template=new TransactionTemplate(manager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        template.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        template.setReadOnly(readOnly);
        return template;
    }
    public Status status() {
        return read.execute(tx->{
            Instant now=quotes.databaseNow(), cutoff=now.minus(settings.retentionHours(),ChronoUnit.HOURS);
            return new Status(settings,now,cutoff,quotes.countUnusedExpired(cutoff),lastRun.get(),delivery.settings().policyVersion(),delivery.tariffs());
        });
    }
    public Run run(boolean dryRun) {
        Run result=(dryRun?read:write).execute(tx->{
            Instant now=quotes.databaseNow(), cutoff=now.minus(settings.retentionHours(),ChronoUnit.HOURS);
            long before=quotes.countUnusedExpired(cutoff);
            int deleted=dryRun?0:quotes.deleteUnusedExpired(cutoff,settings.batchSize());
            return new Run(dryRun,now,cutoff,before,deleted,quotes.countUnusedExpired(cutoff));
        });
        // Publish only after commit succeeds. Informational, per application process.
        lastRun.set(result);
        return result;
    }
}
