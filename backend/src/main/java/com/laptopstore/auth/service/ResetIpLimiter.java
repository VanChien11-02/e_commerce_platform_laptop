package com.laptopstore.auth.service;

import java.time.Instant;
import java.util.LinkedHashMap;
import org.springframework.stereotype.Component;

@Component
public class ResetIpLimiter {
    private record Window(Instant expiry, int count) {}
    private final LinkedHashMap<String, Window> addresses = new LinkedHashMap<>();

    public synchronized boolean allow(String address, Instant now) {
        while (!addresses.isEmpty() && !now.isBefore(addresses.firstEntry().getValue().expiry())) {
            addresses.pollFirstEntry();
        }
        var window = addresses.get(address);
        if (window == null) {
            if (addresses.size() >= 10_000) return false;
            window = new Window(now.plusSeconds(900), 0);
        }
        if (window.count() >= 30) return false;
        addresses.put(address, new Window(window.expiry(), window.count() + 1));
        return true;
    }
}
