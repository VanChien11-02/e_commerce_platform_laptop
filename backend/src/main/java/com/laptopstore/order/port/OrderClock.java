package com.laptopstore.order.port;

import java.time.Instant;

public interface OrderClock {
    Instant now();
}
