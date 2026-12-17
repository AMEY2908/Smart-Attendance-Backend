package com.smartattendance.backend.config;

import io.github.bucket4j.Bucket;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

@Component
public class RateLimiter {
    private record Entry(Bucket bucket, long lastUsed) {}
    private final Map<String, Entry> buckets = new HashMap<>();
    private long nextCleanup;

    public synchronized void check(String key, int perMinute) {
        long now = System.currentTimeMillis();
        if (now >= nextCleanup) {
            buckets.values().removeIf(entry -> now - entry.lastUsed() > 120_000);
            nextCleanup = now + 60_000;
        }
        Entry old = buckets.get(key);
        if (old == null && buckets.size() >= 50_000) throw limited();
        Bucket bucket = old == null ? Bucket.builder()
                .addLimit(limit -> limit.capacity(perMinute).refillGreedy(perMinute, Duration.ofMinutes(1)))
                .build() : old.bucket();
        buckets.put(key, new Entry(bucket, now));
        if (!bucket.tryConsume(1)) throw limited();
    }

    private ResponseStatusException limited() {
        return new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Too many attempts. Try again later.");
    }
}
