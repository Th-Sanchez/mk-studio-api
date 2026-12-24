package com.mkstudio.portal;

import com.mkstudio.auth.AuthCookieService;
import com.mkstudio.portal.dto.StudentPortalProfile;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/student")
public class StudentPortalController {

    private final StudentPortalAuthService authService;
    private final AuthCookieService authCookieService;

    public StudentPortalController(
            StudentPortalAuthService authService,
            AuthCookieService authCookieService
    ) {
        this.authService = authService;
        this.authCookieService = authCookieService;
    }

    @GetMapping("/me")
    public StudentPortalProfile me(
            Authentication authentication,
            HttpServletRequest request,
            HttpServletResponse response
    ) {
        StudentPortalProfile profile = authService.getCurrentStudent(authentication);
        authCookieService.ensureCsrfCookie(request, response);
        return profile;
    }
}
