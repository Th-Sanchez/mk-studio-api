package com.mkstudio.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class ClientIpResolverTest {

    @Test
    void ignoresForwardedForWhenNotTrusted() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("10.0.0.5");
        request.addHeader("X-Forwarded-For", "1.2.3.4");

        assertThat(new ClientIpResolver(false).resolve(request)).isEqualTo("10.0.0.5");
    }

    @Test
    void usesFirstForwardedForWhenTrusted() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("10.0.0.5");
        request.addHeader("X-Forwarded-For", "203.0.113.7, 10.0.0.1");

        assertThat(new ClientIpResolver(true).resolve(request)).isEqualTo("203.0.113.7");
    }

    @Test
    void fallsBackToRemoteAddrWhenForwardedForIsInvalid() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("10.0.0.5");
        request.addHeader("X-Forwarded-For", "<script>alert(1)</script>");

        assertThat(new ClientIpResolver(true).resolve(request)).isEqualTo("10.0.0.5");
    }

    @Test
    void validatesIpFormats() {
        assertThat(ClientIpResolver.isValidIp("192.168.0.1")).isTrue();
        assertThat(ClientIpResolver.isValidIp("2001:db8::1")).isTrue();
        assertThat(ClientIpResolver.isValidIp("999.1.1.1")).isFalse();
        assertThat(ClientIpResolver.isValidIp("not-an-ip")).isFalse();
        assertThat(ClientIpResolver.isValidIp("")).isFalse();
    }
}
