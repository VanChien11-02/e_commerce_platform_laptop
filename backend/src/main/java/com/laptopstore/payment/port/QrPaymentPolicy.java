package com.laptopstore.payment.port;

import java.time.Instant;

public interface QrPaymentPolicy {

    void assertWithinQrHours(Instant dbNow);

    void prepareBeforeStockLock(Long userId);

    QrSessionTerms issueTermsAfterStockLock(String orderCode);
}
