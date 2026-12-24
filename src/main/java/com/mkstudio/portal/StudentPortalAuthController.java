package com.mkstudio.portal;

import com.mkstudio.auth.AuthCookieService;
import com.mkstudio.auth.AuthMessageResponse;
import com.mkstudio.portal.dto.StudentLoginResponse;
import com.mkstudio.portal.dto.StudentOtpRequest;
import com.mkstudio.portal.dto.StudentSessionResult;
import com.mkstudio.portal.dto.StudentVerifyMagicLinkRequest;
import com.mkstudio.portal.dto.StudentVerifyOtpRequest;
import com.mkstudio.security.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/student/auth")
public class StudentPortalAuthController {

    private final StudentPortalAuthService authService;
    private final AuthCookieService authCookieService;
    private final ClientIpResolver clientIpResolver;

    public StudentPortalAuthController(
            StudentPortalAuthService authService,
            AuthCookieService authCookieService,
            ClientIpResolver clientIpResolver
    ) {
        this.authService = authService;
        this.authCookieService = authCookieService;
        this.clientIpResolver = clientIpResolver;
    }

    @PostMapping("/request-otp")
    public AuthMessageResponse requestOtp(
            @Valid @RequestBody StudentOtpRequest request,
            HttpServletRequest httpRequest
    ) {
        return authService.requestOtp(
                request,
                clientIpResolver.resolve(httpRequest),
                httpRequest.getHeader("User-Agent")
        );
    }

    @PostMapping("/verify-otp")
    public StudentLoginResponse verifyOtp(
            @Valid @RequestBody StudentVerifyOtpRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse
    ) {
        StudentSessionResult session = authService.verifyOtp(
                request,
                clientIpResolver.resolve(httpRequest),
                httpRequest.getHeader("User-Agent")
        );
        authCookieService.writeStudentSessionCookies(
                httpResponse,
                session.response().accessToken(),
                session.refreshToken()
        );
        return session.response();
    }

    @PostMapping("/verify-magic-link")
    public StudentLoginResponse verifyMagicLink(
            @Valid @RequestBody StudentVerifyMagicLinkRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse
    ) {
        StudentSessionResult session = authService.verifyMagicLink(
                request,
                clientIpResolver.resolve(httpRequest),
                httpRequest.getHeader("User-Agent")
        );
        authCookieService.writeStudentSessionCookies(
                httpResponse,
                session.response().accessToken(),
                session.refreshToken()
        );
        return session.response();
    }

    @PostMapping("/refresh")
    public StudentLoginResponse refresh(HttpServletRequest request, HttpServletResponse response) {
        String rawRefreshToken = authCookieService
                .extractCookieValue(request, AuthCookieService.STUDENT_REFRESH_TOKEN_COOKIE)
                .orElse(null);
        try {
            StudentSessionResult session = authService.refreshSession(rawRefreshToken);
            authCookieService.writeStudentSessionCookies(
                    response,
                    session.response().accessToken(),
                    session.refreshToken()
            );
            return session.response();
        } catch (BadCredentialsException ex) {
            authCookieService.clearStudentSessionCookies(response);
            throw ex;
        }
    }

    @PostMapping("/logout")
    public AuthMessageResponse logout(HttpServletRequest request, HttpServletResponse response) {
        String rawRefreshToken = authCookieService
                .extractCookieValue(request, AuthCookieService.STUDENT_REFRESH_TOKEN_COOKIE)
                .orElse(null);
        authService.logoutSession(
                rawRefreshToken,
                clientIpResolver.resolve(request),
                request.getHeader("User-Agent")
        );
        authCookieService.clearStudentSessionCookies(response);
        return new AuthMessageResponse("Sessão encerrada com sucesso.");
    }
}
