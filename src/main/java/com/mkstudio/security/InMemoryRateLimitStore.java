package com.mkstudio.security;

import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Implementação em memória (janela fixa) do {@link RateLimitStore}.
 * Adequada para instância única ou fallback local quando Redis estiver indisponível.
 */
public class InMemoryRateLimitStore implements RateLimitStore {

    private static final int CLEANUP_THRESHOLD = 10_000;

    private final Clock clock;
    private final Map<String, Window> windows = new ConcurrentHashMap<>();

    public InMemoryRateLimitStore(Clock clock) {
        this.clock = clock;
    }

    @Override
    public HitResult incrementAndGet(String key, Duration windowDuration) {
        long now = clock.millis();
        long windowMillis = windowDuration.toMillis();
        Window window = windows.compute(key, (k, current) ->
                current == null || current.isExpired(now) ? new Window(now + windowMillis) : current);
        long count = window.counter.incrementAndGet();

        if (windows.size() > CLEANUP_THRESHOLD) {
            windows.values().removeIf(w -> w.isExpired(now));
        }

        long retryAfterSeconds = Math.max(1L, (window.resetAtMillis - now + 999L) / 1000L);
        return new HitResult(count, retryAfterSeconds);
    }

    private static final class Window {
        private final long resetAtMillis;
        private final AtomicLong counter = new AtomicLong();

        private Window(long resetAtMillis) {
            this.resetAtMillis = resetAtMillis;
        }

        private boolean isExpired(long now) {
            return now >= resetAtMillis;
        }
    }
}
