package com.mkstudio.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class RateLimitFilterTest {

    private MutableClock clock;
    private RateLimitFilter filter;

    @BeforeEach
    void setUp() {
        clock = new MutableClock(Instant.parse("2026-12-09T10:00:00Z"));
        filter = new RateLimitFilter(
                List.of(new RateLimitFilter.Rule("login", "POST", "/api/auth/login", 2, Duration.ofMinutes(5))),
                new ClientIpResolver(false),
                clock
        );
    }

    @Test
    void blocksRequestsAboveLimitWithinWindow() throws Exception {
        assertThat(send("POST", "/api/auth/login", "1.1.1.1").getStatus()).isEqualTo(200);
        assertThat(send("POST", "/api/auth/login", "1.1.1.1").getStatus()).isEqualTo(200);

        MockHttpServletResponse blocked = send("POST", "/api/auth/login", "1.1.1.1");
        assertThat(blocked.getStatus()).isEqualTo(429);
        assertThat(blocked.getHeader("Retry-After")).isEqualTo("300");
        assertThat(blocked.getContentAsString()).contains("\"status\":429");
    }

    @Test
    void countsEachIpSeparately() throws Exception {
        send("POST", "/api/auth/login", "1.1.1.1");
        send("POST", "/api/auth/login", "1.1.1.1");

        assertThat(send("POST", "/api/auth/login", "2.2.2.2").getStatus()).isEqualTo(200);
    }

    @Test
    void resetsAfterWindowExpires() throws Exception {
        send("POST", "/api/auth/login", "1.1.1.1");
        send("POST", "/api/auth/login", "1.1.1.1");
        assertThat(send("POST", "/api/auth/login", "1.1.1.1").getStatus()).isEqualTo(429);

        clock.advance(Duration.ofMinutes(5));

        assertThat(send("POST", "/api/auth/login", "1.1.1.1").getStatus()).isEqualTo(200);
    }

    @Test
    void ignoresOtherMethodsAndPaths() throws Exception {
        for (int i = 0; i < 5; i++) {
            assertThat(send("OPTIONS", "/api/auth/login", "1.1.1.1").getStatus()).isEqualTo(200);
            assertThat(send("GET", "/api/health", "1.1.1.1").getStatus()).isEqualTo(200);
        }
    }

    private MockHttpServletResponse send(String method, String path, String ip) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        request.setRemoteAddr(ip);
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        return response;
    }

    private static final class MutableClock extends Clock {
        private Instant instant;

        private MutableClock(Instant instant) {
            this.instant = instant;
        }

        void advance(Duration duration) {
            instant = instant.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }
}
