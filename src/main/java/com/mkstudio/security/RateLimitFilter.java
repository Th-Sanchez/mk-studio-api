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
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Rate limiting por IP para as rotas públicas sensíveis, apoiado por {@link RateLimitStore}
 * (em memória para instância única ou distribuído via Redis para múltiplas instâncias).
 *
 * <p>Não é um bean Spring de propósito: é instanciado no {@code SecurityConfig} e inserido
 * na cadeia de segurança após o filtro de CORS, para que respostas 429 tenham os cabeçalhos
 * CORS e possam ser lidas pelo frontend.
 */
public class RateLimitFilter extends OncePerRequestFilter {

    public record Rule(String name, String method, String path, int maxRequests, Duration window) {
    }

    private final List<Rule> rules;
    private final ClientIpResolver clientIpResolver;
    private final Clock clock;
    private final RateLimitStore store;

    public RateLimitFilter(List<Rule> rules, ClientIpResolver clientIpResolver, Clock clock) {
        this(rules, clientIpResolver, clock, new InMemoryRateLimitStore(clock));
    }

    public RateLimitFilter(
            List<Rule> rules,
            ClientIpResolver clientIpResolver,
            Clock clock,
            RateLimitStore store
    ) {
        this.rules = List.copyOf(rules);
        this.clientIpResolver = clientIpResolver;
        this.clock = clock;
        this.store = store != null ? store : new InMemoryRateLimitStore(clock);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Rule rule = findRule(request);
        if (rule == null) {
            chain.doFilter(request, response);
            return;
        }

        String key = rule.name() + "|" + clientIpResolver.resolve(request);
        RateLimitStore.HitResult result = store.incrementAndGet(key, rule.window());

        if (result.count() > rule.maxRequests()) {
            writeTooManyRequests(response, result.retryAfterSeconds());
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
}
