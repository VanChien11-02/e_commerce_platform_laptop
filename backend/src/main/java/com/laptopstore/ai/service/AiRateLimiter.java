package com.laptopstore.ai.service;

import com.laptopstore.ai.config.AiProperties;
import java.time.Clock;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Service;

/**
 * Bounded per-client sliding-window rate limiter to protect Gemini quota and backend resources.
 */
@Service
public class AiRateLimiter {
    private static final int MAX_TRACKED_CLIENTS = 2000;

    private final AiProperties properties;
    private final Clock clock;
    private final ConcurrentHashMap<String, Bucket> buckets = new ConcurrentHashMap<>();

    public AiRateLimiter(AiProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    public boolean allow(String clientKey) {
        String key = (clientKey == null || clientKey.isBlank()) ? "anonymous" : clientKey.trim();
        long nowSec = clock.instant().getEpochSecond();
        long currentMinute = Math.floorDiv(nowSec, 60);
        long currentHour = Math.floorDiv(nowSec, 3600);

        if (buckets.size() >= MAX_TRACKED_CLIENTS && !buckets.containsKey(key)) {
            evictStale(currentHour);
        }

        Bucket bucket = buckets.computeIfAbsent(key, ignored -> new Bucket(currentMinute, currentHour));
        int minuteLimit = properties.getChat().getRateLimitPerMinute();
        int hourLimit = properties.getChat().getRateLimitPerHour();
        return bucket.tryAcquire(currentMinute, currentHour, minuteLimit, hourLimit);
    }

    private void evictStale(long currentHour) {
        Iterator<Map.Entry<String, Bucket>> it = buckets.entrySet().iterator();
        int removed = 0;
        while (it.hasNext() && (buckets.size() >= MAX_TRACKED_CLIENTS || removed < 100)) {
            Map.Entry<String, Bucket> entry = it.next();
            if (entry.getValue().isStale(currentHour)) {
                it.remove();
                removed++;
            }
        }
        if (buckets.size() >= MAX_TRACKED_CLIENTS) {
            buckets.clear();
        }
    }

    private static final class Bucket {
        private long minuteWindow;
        private int minuteCount;
        private long hourWindow;
        private int hourCount;

        Bucket(long minuteWindow, long hourWindow) {
            this.minuteWindow = minuteWindow;
            this.hourWindow = hourWindow;
        }

        synchronized boolean tryAcquire(long currentMinute, long currentHour, int minuteLimit, int hourLimit) {
            if (currentMinute > minuteWindow) {
                minuteWindow = currentMinute;
                minuteCount = 0;
            }
            if (currentHour > hourWindow) {
                hourWindow = currentHour;
                hourCount = 0;
            }
            if (minuteCount >= minuteLimit || hourCount >= hourLimit) {
                return false;
            }
            minuteCount++;
            hourCount++;
            return true;
        }

        synchronized boolean isStale(long currentHour) {
            return hourWindow < currentHour;
        }
    }
}
