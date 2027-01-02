package com.laptopstore.checkout.delivery;

import org.springframework.core.env.Environment;

/** Backend-only configuration. Never serialize this object into public delivery settings. */
public record GoogleDeliverySettings(String apiKey,String originPlaceId,int timeoutMillis,int maxPerMinute,int maxPerDay,int maxConcurrent) {
    public GoogleDeliverySettings {
        if(apiKey==null||!apiKey.matches("[A-Za-z0-9_-]{20,200}")||originPlaceId==null||!originPlaceId.matches("[A-Za-z0-9_-]{5,300}")
            ||timeoutMillis<500||timeoutMillis>5000||maxPerMinute<2||maxPerMinute>10000||maxPerDay<2||maxPerDay>100000||maxConcurrent<1||maxConcurrent>8)
            throw new IllegalStateException("Cấu hình Google delivery không hợp lệ; cần key, origin place ID và giới hạn request hợp lệ.");
    }
    public static GoogleDeliverySettings from(Environment env){return new GoogleDeliverySettings(
        env.getProperty("app.delivery.google.api-key",""),env.getProperty("app.delivery.google.origin-place-id",""),
        env.getProperty("app.delivery.google.timeout-ms",Integer.class,2500),env.getProperty("app.delivery.google.max-requests-per-minute",Integer.class,20),
        env.getProperty("app.delivery.google.max-requests-per-day",Integer.class,200),env.getProperty("app.delivery.google.max-concurrent",Integer.class,2));}
    @Override public String toString(){return "GoogleDeliverySettings[apiKey=REDACTED, timeoutMillis="+timeoutMillis+", maxPerMinute="+maxPerMinute+", maxPerDay="+maxPerDay+", maxConcurrent="+maxConcurrent+"]";}
}
