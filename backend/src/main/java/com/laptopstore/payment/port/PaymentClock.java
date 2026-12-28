package com.laptopstore.payment.port;

import java.time.Instant;

@FunctionalInterface
public interface PaymentClock {
    Instant now();
}
