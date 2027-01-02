package com.laptopstore.checkout;

import com.laptopstore.checkout.maintenance.*;
import com.laptopstore.payment.config.PaymentSchedulingConfig;
import com.laptopstore.payment.dto.ExpireOverdueResponse;
import com.laptopstore.payment.scheduler.QrExpiryScheduler;
import com.laptopstore.payment.service.PaymentService;
import java.time.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.scheduling.annotation.ScheduledAnnotationBeanPostProcessor;
import org.springframework.scheduling.config.FixedDelayTask;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OutputCaptureExtension.class)
class QuoteCleanupSchedulingTest {
    @Test void flagsIndependentlyRegisterOnlyTheIntendedJobsAndDelayFirstCleanup() {
        for(boolean cleanup:new boolean[]{false,true})for(boolean qr:new boolean[]{false,true}) {
            var payments=mock(PaymentService.class);when(payments.expireOverdueQrOrders(null)).thenReturn(new ExpireOverdueResponse(0,null));
            new ApplicationContextRunner().withUserConfiguration(QuoteCleanupConfiguration.class,QuoteCleanupScheduler.class,PaymentSchedulingConfig.class,QrExpiryScheduler.class)
                .withBean(QuoteMaintenanceService.class,()->mock(QuoteMaintenanceService.class)).withBean(PaymentService.class,()->payments)
                .withPropertyValues("app.checkout.cleanup.enabled="+cleanup,"app.payment.scheduler.enabled="+qr,"app.checkout.cleanup.fixed-delay-ms=120000")
                .run(context->{
                    assertThat(context.getBeanNamesForType(QuoteCleanupScheduler.class)).hasSize(cleanup?1:0);
                    assertThat(context.getBeanNamesForType(QrExpiryScheduler.class)).hasSize(qr?1:0);
                    if(cleanup||qr) {
                        var tasks=context.getBean(ScheduledAnnotationBeanPostProcessor.class).getScheduledTasks();
                        assertThat(tasks).hasSize((cleanup?1:0)+(qr?1:0));
                        if(cleanup)assertThat(tasks.stream().map(t->t.getTask()).filter(t->t.getRunnable().toString().contains("QuoteCleanupScheduler")).map(t->(FixedDelayTask)t).toList())
                            .singleElement().satisfies(t->{assertThat(t.getInitialDelayDuration()).isEqualTo(Duration.ofMinutes(2));assertThat(t.getIntervalDuration()).isEqualTo(Duration.ofMinutes(2));});
                    }
                });
        }
    }
    @Test void unsafeCleanupSettingsFailAtStartup() {
        for(String[] entry:new String[][]{{"retention-hours","0"},{"retention-hours","721"},{"batch-size","0"},{"batch-size","1001"},{"fixed-delay-ms","59999"},{"fixed-delay-ms","86400001"}})
            assertThatThrownBy(()->QuoteCleanupSettings.from(new MockEnvironment().withProperty("app.checkout.cleanup."+entry[0],entry[1]))).isInstanceOf(IllegalStateException.class);
    }
    @Test void failedJobRedactsDatabaseDetailsAndNextInvocationCanSucceed(CapturedOutput output) {
        var service=mock(QuoteMaintenanceService.class);var now=Instant.parse("2027-01-01T00:00:00Z");
        when(service.run(false)).thenThrow(new IllegalStateException("secret-address-and-password"))
            .thenReturn(new QuoteMaintenanceService.Run(false,now,now.minus(Duration.ofHours(24)),3,2,1));
        var job=new QuoteCleanupScheduler(service);
        assertThatCode(job::sweep).doesNotThrowAnyException();job.sweep();
        assertThat(output.getAll()).contains("future scheduled batch will retry","deleted=2", "remainingEligible=1").doesNotContain("secret-address-and-password");
    }
}
