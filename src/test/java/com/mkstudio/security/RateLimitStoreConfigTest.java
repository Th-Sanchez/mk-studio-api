package com.mkstudio.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.mkstudio.config.RateLimitStoreConfig;
import java.net.ServerSocket;
import java.time.Clock;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class RateLimitStoreConfigTest {

    @Test
    void selectsInMemoryStoreByDefaultAndValidatesStoreTypeAndRedisUrl() {
        RateLimitStoreConfig config = new RateLimitStoreConfig();

        RateLimitStore defaultStore = config.rateLimitStore("memory", "", "mkstudio:ratelimit:", 1500, true);
        assertThat(defaultStore).isInstanceOf(InMemoryRateLimitStore.class);

        assertThatThrownBy(() -> config.rateLimitStore("redis", "   ", "mkstudio:ratelimit:", 1500, true))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("app.rate-limit.redis.url");

        assertThatThrownBy(() -> config.rateLimitStore("memcached", "", "mkstudio:ratelimit:", 1500, true))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Valor inválido");
    }

    @Test
    void redisStoreFallsBackToMemoryOrThrowsWhenRedisIsUnreachable() throws Exception {
        int unusedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            unusedPort = socket.getLocalPort();
        }
        String unreachableUrl = "redis://127.0.0.1:" + unusedPort;

        try (RedisRateLimitStore fallbackStore = new RedisRateLimitStore(
                unreachableUrl,
                "mkstudio:test:",
                Duration.ofMillis(200),
                true,
                Clock.systemUTC()
        )) {
            RateLimitStore.HitResult first = fallbackStore.incrementAndGet("login|1.2.3.4", Duration.ofMinutes(5));
            RateLimitStore.HitResult second = fallbackStore.incrementAndGet("login|1.2.3.4", Duration.ofMinutes(5));
            assertThat(first.count()).isEqualTo(1L);
            assertThat(second.count()).isEqualTo(2L);
        }

        try (RedisRateLimitStore strictStore = new RedisRateLimitStore(
                unreachableUrl,
                "mkstudio:test:",
                Duration.ofMillis(200),
                false,
                Clock.systemUTC()
        )) {
            assertThatThrownBy(() -> strictStore.incrementAndGet("login|1.2.3.4", Duration.ofMinutes(5)))
                    .isInstanceOf(RuntimeException.class);
        }
    }
}
