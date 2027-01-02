package com.laptopstore.payment.scheduler;

import com.laptopstore.payment.dto.ExpireOverdueResponse;
import com.laptopstore.payment.service.PaymentService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

@Component
@ConditionalOnProperty(prefix="app.payment.scheduler",name="enabled",havingValue="true",matchIfMissing=true)
public class QrExpiryScheduler {

    private static final Logger log = LoggerFactory.getLogger(QrExpiryScheduler.class);

    private final PaymentService paymentService;

    public QrExpiryScheduler(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @Scheduled(fixedDelayString = "${app.payment.scheduler.fixed-delay-ms:60000}")
    public void sweepOverdueQrOrders() {
        ExpireOverdueResponse response = paymentService.expireOverdueQrOrders(null);
        if (response.expiredCount() > 0) {
            log.info("Expired {} overdue QR orders: {}", response.expiredCount(), response.expiredOrderIds());
        }
    }
}
