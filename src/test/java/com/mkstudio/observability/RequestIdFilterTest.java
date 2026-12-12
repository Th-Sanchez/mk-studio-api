package com.mkstudio.observability;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.MDC;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

@ExtendWith(OutputCaptureExtension.class)
class RequestIdFilterTest {

    private final RequestIdFilter filter = new RequestIdFilter();

    @Test
    void reusesValidIncomingRequestId() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/admin/students");
        request.addHeader("X-Request-Id", "abc-123");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> mdcInsideChain = new AtomicReference<>();

        filter.doFilter(request, response, (req, res) -> mdcInsideChain.set(MDC.get("requestId")));

        assertThat(response.getHeader("X-Request-Id")).isEqualTo("abc-123");
        assertThat(mdcInsideChain.get()).isEqualTo("abc-123");
    }

    @Test
    void generatesIdWhenHeaderMissing() throws Exception {
        MockHttpServletResponse response = send(new MockHttpServletRequest("GET", "/api/admin/students"));

        assertThat(UUID.fromString(response.getHeader("X-Request-Id"))).isNotNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"bad\nid", "{\"x\":1}", "with space", "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"})
    void replacesInvalidIncomingRequestId(String invalid) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/admin/students");
        request.addHeader("X-Request-Id", invalid);

        MockHttpServletResponse response = send(request);

        assertThat(response.getHeader("X-Request-Id")).isNotEqualTo(invalid);
        assertThat(UUID.fromString(response.getHeader("X-Request-Id"))).isNotNull();
    }

    @Test
    void clearsMdcAfterRequestEvenOnException() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/admin/students");
        FilterChain failingChain = (req, res) -> {
            throw new ServletException("boom");
        };

        assertThatThrownBy(() -> filter.doFilter(request, new MockHttpServletResponse(), failingChain))
                .isInstanceOf(ServletException.class);
        assertThat(MDC.get("requestId")).isNull();
    }

    @Test
    void logsAccessLineWithMethodPathStatusAndRequestId(CapturedOutput output) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/admin/students");
        request.setQueryString("search=maria");
        request.addHeader("X-Request-Id", "req-access-1");

        send(request);

        assertThat(output).contains("GET /api/admin/students 200");
        assertThat(output).doesNotContain("maria");
    }

    @Test
    void skipsAccessLogForHealthCheck(CapturedOutput output) throws Exception {
        send(new MockHttpServletRequest("GET", "/api/health"));

        assertThat(output).doesNotContain("/api/health");
    }

    private MockHttpServletResponse send(MockHttpServletRequest request) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, (req, res) -> { });
        return response;
    }
}
