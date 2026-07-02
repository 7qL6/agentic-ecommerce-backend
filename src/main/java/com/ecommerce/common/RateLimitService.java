package com.ecommerce.common;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class RateLimitService {

    private final boolean enabled;
    private final int defaultLimit;
    private final int adminLimit;
    private final long windowSeconds;
    private final Map<String, Window> windows = new ConcurrentHashMap<>();

    public RateLimitService(
            @Value("${app.security.rate-limit.enabled:false}") boolean enabled,
            @Value("${app.security.rate-limit.default-limit:120}") int defaultLimit,
            @Value("${app.security.rate-limit.admin-limit:60}") int adminLimit,
            @Value("${app.security.rate-limit.window-seconds:60}") long windowSeconds) {
        this.enabled = enabled;
        this.defaultLimit = Math.max(1, defaultLimit);
        this.adminLimit = Math.max(1, adminLimit);
        this.windowSeconds = Math.max(1, windowSeconds);
    }

    public RateLimitDecision decide(String key, boolean adminEndpoint) {
        if (!enabled) {
            return RateLimitDecision.allowed(0, windowSeconds);
        }
        String resolvedKey = key == null || key.isBlank() ? "anonymous" : key;
        long now = Instant.now().getEpochSecond();
        long windowStart = now - (now % windowSeconds);
        int limit = adminEndpoint ? adminLimit : defaultLimit;
        Window window = windows.compute(resolvedKey + ":" + windowStart,
                (ignored, existing) -> existing == null ? new Window(windowStart, 1) : existing.increment());
        cleanup(windowStart);
        long resetAfter = Math.max(1, windowStart + windowSeconds - now);
        int remaining = Math.max(0, limit - window.count());
        if (window.count() > limit) {
            return RateLimitDecision.rejected(resetAfter);
        }
        return RateLimitDecision.allowed(remaining, resetAfter);
    }

    public boolean enabled() {
        return enabled;
    }

    public Map<String, Object> summary() {
        return Map.of(
                "enabled", enabled,
                "defaultLimit", defaultLimit,
                "adminLimit", adminLimit,
                "windowSeconds", windowSeconds
        );
    }

    private void cleanup(long currentWindowStart) {
        windows.entrySet().removeIf(entry -> entry.getValue().windowStart() < currentWindowStart - windowSeconds);
    }

    public record RateLimitDecision(boolean allowed, int remaining, long resetAfterSeconds) {
        static RateLimitDecision allowed(int remaining, long resetAfterSeconds) {
            return new RateLimitDecision(true, remaining, resetAfterSeconds);
        }

        static RateLimitDecision rejected(long resetAfterSeconds) {
            return new RateLimitDecision(false, 0, resetAfterSeconds);
        }
    }

    private record Window(long windowStart, int count) {
        private Window increment() {
            return new Window(windowStart, count + 1);
        }
    }
}
