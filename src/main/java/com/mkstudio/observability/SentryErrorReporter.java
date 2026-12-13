package com.mkstudio.observability;

import com.mkstudio.common.NormalizationUtils;
import io.sentry.Sentry;
import io.sentry.SentryEvent;
import io.sentry.protocol.Request;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Integra o envio de exceções inesperadas ao Sentry de forma condicional ao SENTRY_DSN,
 * aplicando sanitização de dados pessoais e cabeçalhos sensíveis (LGPD).
 */
@Component
public class SentryErrorReporter implements ErrorReporter {

    private static final Logger log = LoggerFactory.getLogger(SentryErrorReporter.class);
    private static final Set<String> SENSITIVE_HEADERS = Set.of(
            "authorization",
            "cookie",
            "set-cookie",
            "x-forwarded-for",
            "x-real-ip"
    );

    private final String dsn;
    private final String environment;
    private final String release;
    private final double tracesSampleRate;
    private volatile boolean enabled;

    public SentryErrorReporter(
            @Value("${app.sentry.dsn:}") String dsn,
            @Value("${app.sentry.environment:dev}") String environment,
            @Value("${app.sentry.release:}") String release,
            @Value("${app.sentry.traces-sample-rate:0.0}") double tracesSampleRate
    ) {
        this.dsn = dsn;
        this.environment = environment;
        this.release = release;
        this.tracesSampleRate = tracesSampleRate;
    }

    @PostConstruct
    void init() {
        String trimmedDsn = NormalizationUtils.trimToNull(dsn);
        if (trimmedDsn == null) {
            this.enabled = false;
            log.info("Sentry desabilitado (SENTRY_DSN não configurado).");
            return;
        }

        double clampedSampleRate = Math.max(0.0, Math.min(1.0, tracesSampleRate));
        String trimmedRelease = NormalizationUtils.trimToNull(release);

        Sentry.init(options -> {
            options.setDsn(trimmedDsn);
            options.setEnvironment(environment);
            if (trimmedRelease != null) {
                options.setRelease(trimmedRelease);
            }
            options.setSendDefaultPii(false);
            options.setTracesSampleRate(clampedSampleRate);
            options.setBeforeSend((event, hint) -> sanitizeEvent(event));
        });

        this.enabled = true;
        log.info("Sentry habilitado para o ambiente '{}' (tracesSampleRate={}).", environment, clampedSampleRate);
    }

    @PreDestroy
    void shutdown() {
        if (enabled) {
            Sentry.close();
            this.enabled = false;
        }
    }

    public boolean isEnabled() {
        return enabled;
    }

    @Override
    public void captureException(Throwable throwable, Map<String, String> tags) {
        if (!enabled || throwable == null) {
            return;
        }

        Sentry.withScope(scope -> {
            String requestId = MDC.get(RequestIdFilter.MDC_KEY);
            if (requestId != null && !requestId.isBlank()) {
                scope.setTag("request_id", requestId);
            }
            if (tags != null) {
                tags.forEach((key, value) -> {
                    if (key != null && !key.isBlank() && value != null) {
                        scope.setTag(key, value);
                    }
                });
            }
            Sentry.captureException(throwable);
        });
    }

    static SentryEvent sanitizeEvent(SentryEvent event) {
        if (event == null) {
            return null;
        }
        event.setUser(null);

        Request request = event.getRequest();
        if (request != null) {
            request.setData(null);
            request.setCookies(null);
            request.setQueryString(null);

            Map<String, String> originalHeaders = request.getHeaders();
            if (originalHeaders != null) {
                Map<String, String> sanitizedHeaders = new LinkedHashMap<>();
                originalHeaders.forEach((key, value) -> {
                    if (key != null && !SENSITIVE_HEADERS.contains(key.toLowerCase(Locale.ROOT))) {
                        sanitizedHeaders.put(key, value);
                    }
                });
                request.setHeaders(sanitizedHeaders);
            }
        }
        return event;
    }
}
