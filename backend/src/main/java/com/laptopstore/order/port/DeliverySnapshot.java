package com.laptopstore.order.port;

import java.util.UUID;

/** Bản sao bất biến do checkout cấp; order lưu và đọc lại, không tính phí theo catalog hiện tại. */
public record DeliverySnapshot(
    UUID quoteId, Method method, String provider, String originAddress, String destinationAddress,
    Long distanceMeters, long fee, String etaLabel, String policyVersion
) {
    public enum Method { PICKUP, STANDARD, EXPRESS }
}
