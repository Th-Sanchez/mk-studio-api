package com.mkstudio.security;

import java.time.Duration;

public interface RateLimitStore {

    record HitResult(long count, long retryAfterSeconds) {
    }

    HitResult incrementAndGet(String key, Duration window);
}
