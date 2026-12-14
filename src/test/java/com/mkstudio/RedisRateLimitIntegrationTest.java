package com.mkstudio;

import static org.assertj.core.api.Assertions.assertThat;

import com.mkstudio.security.ClientIpResolver;
import com.mkstudio.security.RateLimitFilter;
import com.mkstudio.security.RedisRateLimitStore;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

@Testcontainers(disabledWithoutDocker = true)
class RedisRateLimitIntegrationTest {

    @Container
    static final GenericContainer<?> redis = new GenericContainer<>(DockerImageName.parse("redis:7-alpine"))
            .withExposedPorts(6379);

    @Test
    void enforcesSharedRateLimitAcrossMultipleApiInstancesUsingRedis() throws Exception {
        String redisUrl = "redis://" + redis.getHost() + ":" + redis.getMappedPort(6379);
        String prefix = "mkstudio:it:" + UUID.randomUUID() + ":";
        List<RateLimitFilter.Rule> rules = List.of(
                new RateLimitFilter.Rule("login", "POST", "/api/auth/login", 2, Duration.ofSeconds(1)),
                new RateLimitFilter.Rule("register", "POST", "/api/public/registrations", 2, Duration.ofMinutes(5))
        );
        ClientIpResolver ipResolver = new ClientIpResolver(false);

        try (RedisRateLimitStore instanceAStore = new RedisRateLimitStore(
                     redisUrl, prefix, Duration.ofSeconds(2), false, Clock.systemUTC());
             RedisRateLimitStore instanceBStore = new RedisRateLimitStore(
                     redisUrl, prefix, Duration.ofSeconds(2), false, Clock.systemUTC())) {

            RateLimitFilter instanceA = new RateLimitFilter(rules, ipResolver, Clock.systemUTC(), instanceAStore);
            RateLimitFilter instanceB = new RateLimitFilter(rules, ipResolver, Clock.systemUTC(), instanceBStore);

            // Requisição 1 na instância A e requisição 2 na instância B compartilham o mesmo contador no Redis
            assertThat(send(instanceA, "POST", "/api/auth/login", "198.51.100.10").getStatus()).isEqualTo(200);
            assertThat(send(instanceB, "POST", "/api/auth/login", "198.51.100.10").getStatus()).isEqualTo(200);

            // Requisição 3 em qualquer réplica excede o limite global
            MockHttpServletResponse blocked = send(instanceA, "POST", "/api/auth/login", "198.51.100.10");
            assertThat(blocked.getStatus()).isEqualTo(429);
            assertThat(blocked.getHeader("Retry-After")).isNotBlank();

            // Outro IP continua liberado normalmente
            assertThat(send(instanceB, "POST", "/api/auth/login", "198.51.100.11").getStatus()).isEqualTo(200);

            // Após expiração da janela (1s), o Redis zera a chave automaticamente
            Thread.sleep(1150L);
            assertThat(send(instanceB, "POST", "/api/auth/login", "198.51.100.10").getStatus()).isEqualTo(200);
        }
    }

    private static MockHttpServletResponse send(RateLimitFilter filter, String method, String path, String ip)
            throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        request.setRemoteAddr(ip);
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        return response;
    }
}
