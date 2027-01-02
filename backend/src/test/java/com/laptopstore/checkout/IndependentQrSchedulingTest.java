package com.laptopstore.checkout;

import com.laptopstore.payment.scheduler.QrExpiryScheduler;
import com.laptopstore.payment.service.PaymentService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.mock;

class IndependentQrSchedulingTest {
    @Test void disablingQrJobRemovesItEvenWhenAnotherFeatureUsesScheduling() {
        new ApplicationContextRunner().withBean(PaymentService.class,()->mock(PaymentService.class))
            .withUserConfiguration(QrExpiryScheduler.class).withPropertyValues("app.payment.scheduler.enabled=false")
            .run(context->assertThat(context).doesNotHaveBean(QrExpiryScheduler.class));
    }
}
