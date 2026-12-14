package com.mkstudio.security;

import io.lettuce.core.ClientOptions;
import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisURI;
import io.lettuce.core.ScriptOutputType;
import io.lettuce.core.SocketOptions;
import io.lettuce.core.api.StatefulRedisConnection;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Implementação distribuída de {@link RateLimitStore} apoiada em Redis via Lettuce,
 * executando incremento + expiração atômicos via script Lua (janela fixa).
 */
public class RedisRateLimitStore implements RateLimitStore, AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(RedisRateLimitStore.class);

    private static final String FIXED_WINDOW_LUA = """
            local count = redis.call('INCR', KEYS[1])
            if count == 1 then
                redis.call('PEXPIRE', KEYS[1], ARGV[1])
            end
            local pttl = redis.call('PTTL', KEYS[1])
            if pttl < 0 then
                redis.call('PEXPIRE', KEYS[1], ARGV[1])
                pttl = tonumber(ARGV[1])
            end
            return {count, pttl}
            """;

    private final RedisClient redisClient;
    private final String keyPrefix;
    private final boolean fallbackToMemoryOnError;
    private final InMemoryRateLimitStore memoryFallback;
    private final Object connectionLock = new Object();
    private volatile StatefulRedisConnection<String, String> connection;

    public RedisRateLimitStore(
            String redisUrl,
            String keyPrefix,
            Duration commandTimeout,
            boolean fallbackToMemoryOnError,
            Clock clock
    ) {
        if (redisUrl == null || redisUrl.isBlank()) {
            throw new IllegalArgumentException("URL do Redis não pode ser vazia.");
        }
        RedisURI uri = RedisURI.create(redisUrl.trim());
        Duration effectiveTimeout = (commandTimeout == null || commandTimeout.isNegative() || commandTimeout.isZero())
                ? Duration.ofMillis(1500)
                : commandTimeout;
        uri.setTimeout(effectiveTimeout);

        this.redisClient = RedisClient.create(uri);
        this.redisClient.setOptions(ClientOptions.builder()
                .socketOptions(SocketOptions.builder().connectTimeout(effectiveTimeout).build())
                .build());
        this.keyPrefix = (keyPrefix == null || keyPrefix.isBlank()) ? "mkstudio:ratelimit:" : keyPrefix.trim();
        this.fallbackToMemoryOnError = fallbackToMemoryOnError;
        this.memoryFallback = new InMemoryRateLimitStore(clock);
    }

    @Override
    public HitResult incrementAndGet(String key, Duration window) {
        String fullKey = keyPrefix + key;
        String windowMillis = String.valueOf(Math.max(1L, window.toMillis()));

        try {
            StatefulRedisConnection<String, String> conn = ensureConnection();
            List<Object> result = conn.sync().eval(
                    FIXED_WINDOW_LUA,
                    ScriptOutputType.MULTI,
                    new String[]{fullKey},
                    windowMillis
            );
            long count = ((Number) result.get(0)).longValue();
            long pttlMillis = ((Number) result.get(1)).longValue();
            long retryAfterSeconds = Math.max(1L, (pttlMillis + 999L) / 1000L);
            return new HitResult(count, retryAfterSeconds);
        } catch (RuntimeException ex) {
            resetClosedConnection();
            if (fallbackToMemoryOnError) {
                log.warn(
                        "Falha ao consultar Redis para rate limiting ({}); aplicando fallback em memória.",
                        ex.getClass().getSimpleName()
                );
                return memoryFallback.incrementAndGet(key, window);
            }
            throw ex;
        }
    }

    private StatefulRedisConnection<String, String> ensureConnection() {
        StatefulRedisConnection<String, String> current = connection;
        if (current != null && current.isOpen()) {
            return current;
        }
        synchronized (connectionLock) {
            current = connection;
            if (current == null || !current.isOpen()) {
                connection = redisClient.connect();
            }
            return connection;
        }
    }

    private void resetClosedConnection() {
        StatefulRedisConnection<String, String> current = connection;
        if (current != null && !current.isOpen()) {
            synchronized (connectionLock) {
                if (connection == current && !current.isOpen()) {
                    connection = null;
                }
            }
        }
    }

    @Override
    public void close() {
        synchronized (connectionLock) {
            if (connection != null) {
                try {
                    connection.close();
                } catch (RuntimeException ignored) {
                    // Ignora falha de fechamento durante shutdown
                }
                connection = null;
            }
        }
        redisClient.shutdown();
    }
}
