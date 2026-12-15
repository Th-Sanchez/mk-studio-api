package com.mkstudio.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final AuthCookieService authCookieService;

    public AuthController(AuthService authService, AuthCookieService authCookieService) {
        this.authService = authService;
        this.authCookieService = authCookieService;
    }

    @PostMapping("/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest request, HttpServletResponse response) {
        AuthSessionResult session = authService.loginWithSession(request);
        authCookieService.writeSessionCookies(
                response,
                session.response().accessToken(),
                session.refreshToken()
        );
        return session.response();
    }

    @PostMapping("/refresh")
    public LoginResponse refresh(HttpServletRequest request, HttpServletResponse response) {
        String rawRefreshToken = authCookieService
                .extractCookieValue(request, AuthCookieService.REFRESH_TOKEN_COOKIE)
                .orElse(null);
        try {
            AuthSessionResult session = authService.refreshSession(rawRefreshToken);
            authCookieService.writeSessionCookies(
                    response,
                    session.response().accessToken(),
                    session.refreshToken()
            );
            return session.response();
        } catch (BadCredentialsException ex) {
            authCookieService.clearSessionCookies(response);
            throw ex;
        }
    }

    @PostMapping("/logout")
    public AuthMessageResponse logout(HttpServletRequest request, HttpServletResponse response) {
        String rawRefreshToken = authCookieService
                .extractCookieValue(request, AuthCookieService.REFRESH_TOKEN_COOKIE)
                .orElse(null);
        authService.logoutSession(rawRefreshToken);
        authCookieService.clearSessionCookies(response);
        return new AuthMessageResponse("Sessão encerrada com sucesso.");
    }

    @GetMapping("/me")
    public LoginResponse.AuthenticatedUser me(
            Authentication authentication,
            HttpServletRequest request,
            HttpServletResponse response
    ) {
        LoginResponse.AuthenticatedUser currentUser = authService.getCurrentUser(authentication);
        authCookieService.ensureCsrfCookie(request, response);
        return currentUser;
    }

    @PostMapping("/change-password")
    public AuthMessageResponse changePassword(
            Authentication authentication,
            @Valid @RequestBody ChangePasswordRequest request,
            HttpServletResponse response
    ) {
        PasswordChangeSessionResult result = authService.changePasswordWithSession(authentication, request);
        authCookieService.writeSessionCookies(
                response,
                result.session().response().accessToken(),
                result.session().refreshToken()
        );
        return result.message();
    }

    @PostMapping("/forgot-password")
    public AuthMessageResponse forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        return authService.requestPasswordReset(request);
    }

    @PostMapping("/reset-password")
    public AuthMessageResponse resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        return authService.resetPassword(request);
    }
}
