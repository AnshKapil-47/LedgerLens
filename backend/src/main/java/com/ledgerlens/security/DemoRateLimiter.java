package com.ledgerlens.security;

import com.ledgerlens.config.DemoRateLimitProperties;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * In-memory per-IP rate limiter for the public showcase to prevent upload spam and unexpected AI API costs.
 */
public class DemoRateLimiter {

    private final DemoRateLimitProperties config;
    private final ConcurrentHashMap<String, Bucket> buckets = new ConcurrentHashMap<>();

    public DemoRateLimiter(DemoRateLimitProperties config) {
        this.config = config;
    }

    public RateDecision tryConsume(String clientIp, boolean isUpload) {
        String key = (isUpload ? "upload:" : "op:") + (clientIp == null || clientIp.isBlank() ? "unknown" : clientIp);
        long now = Instant.now().getEpochSecond();
        long window = Math.max(1, config.getWindowSeconds());
        int limit = isUpload ? config.getMaxUploadsPerHour() : config.getMaxExpensiveOpsPerHour();

        if (buckets.size() > config.getMaxTrackedIps()) {
            buckets.entrySet().removeIf(e -> now - e.getValue().windowStartEpochSec >= window);
        }

        Bucket bucket = buckets.compute(key, (k, existing) -> {
            if (existing == null || now - existing.windowStartEpochSec >= window) {
                return new Bucket(now, new AtomicInteger(1));
            }
            existing.count.incrementAndGet();
            return existing;
        });

        int current = bucket.count.get();
        if (current > limit) {
            long retryAfter = Math.max(1, window - (now - bucket.windowStartEpochSec));
            return new RateDecision(false, retryAfter);
        }
        return new RateDecision(true, 0);
    }

    public record RateDecision(boolean allowed, long retryAfterSeconds) {
    }

    private static final class Bucket {
        final long windowStartEpochSec;
        final AtomicInteger count;

        Bucket(long windowStartEpochSec, AtomicInteger count) {
            this.windowStartEpochSec = windowStartEpochSec;
            this.count = count;
        }
    }
}
