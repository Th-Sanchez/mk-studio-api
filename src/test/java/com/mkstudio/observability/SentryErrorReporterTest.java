package com.mkstudio.observability;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;

import io.sentry.SentryEvent;
import io.sentry.protocol.Request;
import io.sentry.protocol.User;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SentryErrorReporterTest {

    @Test
    void staysDisabledAndNoOpWhenDsnIsBlank() {
        SentryErrorReporter reporter = new SentryErrorReporter("   ", "test", "1.0.0", 0.0);
        reporter.init();

        assertThat(reporter.isEnabled()).isFalse();
        assertThatNoException().isThrownBy(() ->
                reporter.captureException(new IllegalStateException("erro-teste"), Map.of("http_status", "500"))
        );
    }

    @Test
    void sanitizeEventRemovesPiiPayloadQueryStringCookiesAndSensitiveHeaders() {
        User user = new User();
        user.setEmail("aluno@exemplo.com");
        user.setIpAddress("203.0.113.10");

        Request request = new Request();
        request.setData("{\"fullName\":\"Maria\",\"phone\":\"11999998888\"}");
        request.setCookies("session=abc");
        request.setQueryString("search=Maria&token=secret");
        request.setHeaders(Map.of(
                "Authorization", "Bearer jwt-secreto",
                "Cookie", "session=abc",
                "X-Forwarded-For", "203.0.113.10",
                "X-Real-IP", "203.0.113.10",
                "X-Request-Id", "req-123"
        ));

        SentryEvent event = new SentryEvent();
        event.setUser(user);
        event.setRequest(request);

        SentryEvent sanitized = SentryErrorReporter.sanitizeEvent(event);

        assertThat(sanitized.getUser()).isNull();
        assertThat(sanitized.getRequest()).isNotNull();
        assertThat(sanitized.getRequest().getData()).isNull();
        assertThat(sanitized.getRequest().getCookies()).isNull();
        assertThat(sanitized.getRequest().getQueryString()).isNull();
        assertThat(sanitized.getRequest().getHeaders())
                .containsOnlyKeys("X-Request-Id")
                .containsEntry("X-Request-Id", "req-123");
    }
}
