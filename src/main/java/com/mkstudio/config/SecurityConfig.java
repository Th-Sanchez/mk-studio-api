package com.mkstudio.config;

import com.mkstudio.auth.AuthCookieService;
import com.mkstudio.observability.RequestIdFilter;
import com.mkstudio.security.ClientIpResolver;
import com.mkstudio.security.CookieOrHeaderBearerTokenResolver;
import com.mkstudio.security.CsrfProtectionFilter;
import com.mkstudio.security.InMemoryRateLimitStore;
import com.mkstudio.security.RateLimitFilter;
import com.mkstudio.security.RateLimitStore;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.security.web.header.writers.StaticHeadersWriter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Value("${app.cors.allowed-origins}")
    private String allowedOrigins;

    @Value("${app.security.jwt-secret}")
    private String jwtSecret;

    @Value("${app.security.hsts-always:false}")
    private boolean hstsAlways;

    @Value("${app.rate-limit.login.max-requests:10}")
    private int loginMaxRequests;

    @Value("${app.rate-limit.login.window-minutes:5}")
    private long loginWindowMinutes;

    @Value("${app.rate-limit.forgot-password.max-requests:5}")
    private int forgotPasswordMaxRequests;

    @Value("${app.rate-limit.forgot-password.window-minutes:15}")
    private long forgotPasswordWindowMinutes;

    @Value("${app.rate-limit.reset-password.max-requests:10}")
    private int resetPasswordMaxRequests;

    @Value("${app.rate-limit.reset-password.window-minutes:15}")
    private long resetPasswordWindowMinutes;

    @Value("${app.rate-limit.registration.max-requests:5}")
    private int registrationMaxRequests;

    @Value("${app.rate-limit.registration.window-minutes:10}")
    private long registrationWindowMinutes;

    @Value("${app.rate-limit.refresh.max-requests:30}")
    private int refreshMaxRequests;

    @Value("${app.rate-limit.refresh.window-minutes:5}")
    private long refreshWindowMinutes;

    @Value("${app.rate-limit.student-otp-request.max-requests:5}")
    private int studentOtpRequestMaxRequests;

    @Value("${app.rate-limit.student-otp-request.window-minutes:10}")
    private long studentOtpRequestWindowMinutes;

    @Value("${app.rate-limit.student-otp-verify.max-requests:10}")
    private int studentOtpVerifyMaxRequests;

    @Value("${app.rate-limit.student-otp-verify.window-minutes:10}")
    private long studentOtpVerifyWindowMinutes;

    @Value("${app.rate-limit.student-magic-link-verify.max-requests:10}")
    private int studentMagicLinkVerifyMaxRequests;

    @Value("${app.rate-limit.student-magic-link-verify.window-minutes:10}")
    private long studentMagicLinkVerifyWindowMinutes;

    @Value("${app.rate-limit.student-refresh.max-requests:30}")
    private int studentRefreshMaxRequests;

    @Value("${app.rate-limit.student-refresh.window-minutes:5}")
    private long studentRefreshWindowMinutes;

    private final ClientIpResolver clientIpResolver;
    private final RateLimitStore rateLimitStore;

    public SecurityConfig(
            ClientIpResolver clientIpResolver,
            ObjectProvider<RateLimitStore> rateLimitStoreProvider
    ) {
        this.clientIpResolver = clientIpResolver;
        this.rateLimitStore = rateLimitStoreProvider.getIfAvailable(
                () -> new InMemoryRateLimitStore(Clock.systemUTC())
        );
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(Customizer.withDefaults())
                .headers(headers -> headers
                        .contentTypeOptions(Customizer.withDefaults())
                        .frameOptions(frame -> frame.deny())
                        .referrerPolicy(referrer -> referrer
                                .policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.NO_REFERRER))
                        .contentSecurityPolicy(csp -> csp
                                .policyDirectives(
                                        "default-src 'none'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'"
                                ))
                        .httpStrictTransportSecurity(hsts -> hsts
                                .includeSubDomains(true)
                                .maxAgeInSeconds(31536000)
                                .requestMatcher(request -> hstsAlways || request.isSecure()))
                        .addHeaderWriter(new StaticHeadersWriter(
                                "Permissions-Policy",
                                "camera=(), microphone=(), geolocation=(), payment=(), usb=()"
                        ))
                )
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers("/api/health", "/api/public/**").permitAll()
                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/auth/login",
                                "/api/auth/refresh",
                                "/api/auth/logout",
                                "/api/auth/forgot-password",
                                "/api/auth/reset-password",
                                "/api/student/auth/request-otp",
                                "/api/student/auth/verify-otp",
                                "/api/student/auth/verify-magic-link",
                                "/api/student/auth/refresh",
                                "/api/student/auth/logout"
                        ).permitAll()
                        .requestMatchers("/api/auth/me", "/api/auth/change-password")
                        .hasAnyAuthority("SCOPE_ADMIN", "SCOPE_INSTRUCTOR")
                        .requestMatchers("/api/student/**").hasAuthority("SCOPE_STUDENT")
                        .requestMatchers(HttpMethod.GET,
                                "/api/admin/students",
                                "/api/admin/students/summary",
                                "/api/admin/students/reassessments-due",
                                "/api/admin/students/*",
                                "/api/admin/students/*/anamnesis",
                                "/api/admin/students/*/training-notes",
                                "/api/admin/students/*/workouts",
                                "/api/admin/students/*/workouts/*/exercises/*/logs",
                                "/api/admin/students/*/evolution-photos",
                                "/api/admin/students/*/evolution-photos/*/content",
                                "/api/admin/students/*/credits",
                                "/api/admin/sessions",
                                "/api/admin/sessions/students/*",
                                "/api/admin/reminders/churn-risk"
                        ).hasAnyAuthority("SCOPE_ADMIN", "SCOPE_INSTRUCTOR")
                        .requestMatchers(HttpMethod.POST,
                                "/api/admin/students/*/training-notes",
                                "/api/admin/students/*/workouts",
                                "/api/admin/students/*/workouts/*/duplicate",
                                "/api/admin/students/*/workouts/*/exercises/*/logs",
                                "/api/admin/students/*/evolution-photos"
                        ).hasAnyAuthority("SCOPE_ADMIN", "SCOPE_INSTRUCTOR")
                        .requestMatchers(HttpMethod.PUT,
                                "/api/admin/students/*/training-notes/*",
                                "/api/admin/students/*/workouts/*"
                        ).hasAnyAuthority("SCOPE_ADMIN", "SCOPE_INSTRUCTOR")
                        .requestMatchers(HttpMethod.PATCH, "/api/admin/sessions/*/attendance")
                        .hasAnyAuthority("SCOPE_ADMIN", "SCOPE_INSTRUCTOR")
                        .requestMatchers("/api/admin/**").hasAuthority("SCOPE_ADMIN")
                        .anyRequest().authenticated()
                )
                .oauth2ResourceServer(oauth2 -> oauth2
                        .bearerTokenResolver(bearerTokenResolver())
                        .jwt(Customizer.withDefaults()))
                .addFilterAfter(new CsrfProtectionFilter(), CorsFilter.class)
                .addFilterAfter(rateLimitFilter(), CorsFilter.class)
                .build();
    }

    @Bean
    public BearerTokenResolver bearerTokenResolver() {
        return new CookieOrHeaderBearerTokenResolver();
    }

    private RateLimitFilter rateLimitFilter() {
        return new RateLimitFilter(
                List.of(
                        new RateLimitFilter.Rule("login", "POST", "/api/auth/login",
                                loginMaxRequests, Duration.ofMinutes(loginWindowMinutes)),
                        new RateLimitFilter.Rule("forgot-password", "POST", "/api/auth/forgot-password",
                                forgotPasswordMaxRequests, Duration.ofMinutes(forgotPasswordWindowMinutes)),
                        new RateLimitFilter.Rule("reset-password", "POST", "/api/auth/reset-password",
                                resetPasswordMaxRequests, Duration.ofMinutes(resetPasswordWindowMinutes)),
                        new RateLimitFilter.Rule("registration", "POST", "/api/public/registrations",
                                registrationMaxRequests, Duration.ofMinutes(registrationWindowMinutes)),
                        new RateLimitFilter.Rule("refresh", "POST", "/api/auth/refresh",
                                refreshMaxRequests, Duration.ofMinutes(refreshWindowMinutes)),
                        new RateLimitFilter.Rule("student-otp-request", "POST", "/api/student/auth/request-otp",
                                studentOtpRequestMaxRequests, Duration.ofMinutes(studentOtpRequestWindowMinutes)),
                        new RateLimitFilter.Rule("student-otp-verify", "POST", "/api/student/auth/verify-otp",
                                studentOtpVerifyMaxRequests, Duration.ofMinutes(studentOtpVerifyWindowMinutes)),
                        new RateLimitFilter.Rule("student-magic-link-verify", "POST", "/api/student/auth/verify-magic-link",
                                studentMagicLinkVerifyMaxRequests, Duration.ofMinutes(studentMagicLinkVerifyWindowMinutes)),
                        new RateLimitFilter.Rule("student-refresh", "POST", "/api/student/auth/refresh",
                                studentRefreshMaxRequests, Duration.ofMinutes(studentRefreshWindowMinutes))
                ),
                clientIpResolver,
                Clock.systemUTC(),
                rateLimitStore
        );
    }

    @Bean
    public JwtDecoder jwtDecoder() {
        return NimbusJwtDecoder.withSecretKey(secretKey())
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
    }

    @Bean
    public JwtEncoder jwtEncoder() {
        return new NimbusJwtEncoder(new ImmutableSecret<>(secretKey()));
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        List<String> origins = Arrays.stream(allowedOrigins.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();

        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(origins);
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of(
                "Authorization",
                "Content-Type",
                "Accept",
                RequestIdFilter.HEADER,
                AuthCookieService.CSRF_HEADER_NAME
        ));
        configuration.setExposedHeaders(List.of("Retry-After", "Content-Disposition", RequestIdFilter.HEADER));
        // Necessário para envio de cookies HttpOnly e header CSRF X-XSRF-TOKEN em chamadas cross-origin dev/compatibilidade.
        configuration.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    private SecretKey secretKey() {
        byte[] keyBytes = jwtSecret.getBytes(StandardCharsets.UTF_8);
        if (keyBytes.length < 32) {
            throw new IllegalStateException("app.security.jwt-secret deve ter no mínimo 32 caracteres.");
        }
        return new SecretKeySpec(keyBytes, "HmacSHA256");
    }
}
