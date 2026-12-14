package com.mkstudio.config;

import com.mkstudio.security.InMemoryRateLimitStore;
import com.mkstudio.security.RateLimitStore;
import com.mkstudio.security.RedisRateLimitStore;
import java.time.Clock;
import java.time.Duration;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RateLimitStoreConfig {

    @Bean
    public RateLimitStore rateLimitStore(
            @Value("${app.rate-limit.store:memory}") String storeType,
            @Value("${app.rate-limit.redis.url:}") String redisUrl,
            @Value("${app.rate-limit.redis.key-prefix:mkstudio:ratelimit:}") String keyPrefix,
            @Value("${app.rate-limit.redis.timeout-ms:1500}") long timeoutMs,
            @Value("${app.rate-limit.redis.fallback-to-memory-on-error:true}") boolean fallbackToMemoryOnError
    ) {
        String normalized = storeType == null ? "memory" : storeType.trim().toLowerCase(Locale.ROOT);
        Clock clock = Clock.systemUTC();

        return switch (normalized) {
            case "", "memory" -> new InMemoryRateLimitStore(clock);
            case "redis" -> {
                if (redisUrl == null || redisUrl.isBlank()) {
                    throw new IllegalStateException(
                            "app.rate-limit.redis.url deve ser definida quando app.rate-limit.store=redis."
                    );
                }
                yield new RedisRateLimitStore(
                        redisUrl,
                        keyPrefix,
                        Duration.ofMillis(timeoutMs),
                        fallbackToMemoryOnError,
                        clock
                );
            }
            default -> throw new IllegalArgumentException(
                    "Valor inválido para app.rate-limit.store: '" + storeType + "'. Use 'memory' ou 'redis'."
            );
        };
    }
}
