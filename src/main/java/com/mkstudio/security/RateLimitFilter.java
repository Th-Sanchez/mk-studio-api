package com.mkstudio.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Rate limiting em memória (janela fixa por IP) para as rotas públicas sensíveis.
 *
 * <p>Adequado para uma única instância (Render free). Com múltiplas instâncias, o limite
 * passa a valer por instância — nesse caso, migrar para um armazenamento compartilhado (ex.: Redis).
 *
 * <p>Não é um bean Spring de propósito: é instanciado no {@code SecurityConfig} e inserido
 * na cadeia de segurança após o filtro de CORS, para que respostas 429 tenham os cabeçalhos
 * CORS e possam ser lidas pelo frontend.
 */
public class RateLimitFilter extends OncePerRequestFilter {

    public record Rule(String name, String method, String path, int maxRequests, Duration window) {
    }

    private static final int CLEANUP_THRESHOLD = 10_000;

    private final List<Rule> rules;
    private final ClientIpResolver clientIpResolver;
    private final Clock clock;
    private final Map<String, Window> windows = new ConcurrentHashMap<>();

    public RateLimitFilter(List<Rule> rules, ClientIpResolver clientIpResolver, Clock clock) {
        this.rules = List.copyOf(rules);
        this.clientIpResolver = clientIpResolver;
        this.clock = clock;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Rule rule = findRule(request);
        if (rule == null) {
            chain.doFilter(request, response);
            return;
        }

        long now = clock.millis();
        String key = rule.name() + "|" + clientIpResolver.resolve(request);
        Window window = windows.compute(key, (k, current) ->
                current == null || current.isExpired(now) ? new Window(now + rule.window().toMillis()) : current);
        long count = window.counter.incrementAndGet();

        if (windows.size() > CLEANUP_THRESHOLD) {
            windows.values().removeIf(w -> w.isExpired(now));
        }

        if (count > rule.maxRequests()) {
            long retryAfterSeconds = Math.max(1, (window.resetAtMillis - now + 999) / 1000);
            writeTooManyRequests(response, retryAfterSeconds);
            return;
        }

        chain.doFilter(request, response);
    }

    private Rule findRule(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        if (path.length() > 1 && path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        for (Rule rule : rules) {
            if (rule.method().equalsIgnoreCase(request.getMethod()) && rule.path().equals(path)) {
                return rule;
            }
        }
        return null;
    }

    private void writeTooManyRequests(HttpServletResponse response, long retryAfterSeconds) throws IOException {
        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setHeader("Retry-After", String.valueOf(retryAfterSeconds));
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        // Mesmo formato de com.mkstudio.common.ApiError (montado manualmente: valores fixos, sem escape necessário)
        String body = "{\"timestamp\":\"" + Instant.now(clock) + "\","
                + "\"status\":429,"
                + "\"error\":\"Too Many Requests\","
                + "\"message\":\"Muitas tentativas em pouco tempo. Aguarde alguns minutos e tente novamente.\"}";
        response.getWriter().write(body);
    }

    private static final class Window {
        private final long resetAtMillis;
        private final AtomicLong counter = new AtomicLong();

        private Window(long resetAtMillis) {
            this.resetAtMillis = resetAtMillis;
        }

        private boolean isExpired(long now) {
            return now >= resetAtMillis;
        }
    }
}
