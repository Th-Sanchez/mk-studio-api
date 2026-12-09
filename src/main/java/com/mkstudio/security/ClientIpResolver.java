package com.mkstudio.security;

import jakarta.servlet.http.HttpServletRequest;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Resolve o IP real do cliente.
 *
 * <p>O cabeçalho {@code X-Forwarded-For} só é considerado quando
 * {@code app.security.trust-forwarded-for=true}, ou seja, quando a API roda atrás de um
 * proxy confiável que sobrescreve/sanitiza o cabeçalho (ex.: Render). Caso contrário,
 * qualquer cliente poderia forjar o IP gravado no aceite dos termos ou burlar o rate limiting.
 */
@Component
public class ClientIpResolver {

    private static final int MAX_IP_LENGTH = 64;
    private static final Pattern IPV4 = Pattern.compile("^(\\d{1,3})(\\.\\d{1,3}){3}$");
    private static final Pattern IPV6 = Pattern.compile("^[0-9a-fA-F:.]{2,45}$");

    private final boolean trustForwardedFor;

    public ClientIpResolver(@Value("${app.security.trust-forwarded-for:false}") boolean trustForwardedFor) {
        this.trustForwardedFor = trustForwardedFor;
    }

    public String resolve(HttpServletRequest request) {
        if (trustForwardedFor) {
            String forwarded = request.getHeader("X-Forwarded-For");
            if (forwarded != null && !forwarded.isBlank()) {
                String candidate = forwarded.split(",")[0].trim();
                if (isValidIp(candidate)) {
                    return candidate;
                }
            }
        }
        return request.getRemoteAddr();
    }

    static boolean isValidIp(String value) {
        if (value == null || value.isEmpty() || value.length() > MAX_IP_LENGTH) {
            return false;
        }
        if (IPV4.matcher(value).matches()) {
            for (String octet : value.split("\\.")) {
                if (Integer.parseInt(octet) > 255) {
                    return false;
                }
            }
            return true;
        }
        return value.contains(":") && IPV6.matcher(value).matches();
    }
}
