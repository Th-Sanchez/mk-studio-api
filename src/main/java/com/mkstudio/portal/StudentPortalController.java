package com.mkstudio.portal;

import com.mkstudio.auth.AuthCookieService;
import com.mkstudio.portal.dto.CompleteWorkoutRequest;
import com.mkstudio.portal.dto.StudentBillingResponse;
import com.mkstudio.portal.dto.StudentEvolutionResponse;
import com.mkstudio.portal.dto.StudentPortalProfile;
import com.mkstudio.portal.dto.StudentScheduleResponse;
import com.mkstudio.portal.dto.StudentSessionChangeRequest;
import com.mkstudio.portal.dto.StudentSessionRequestResponse;
import com.mkstudio.portal.dto.StudentWorkoutCompletionResponse;
import com.mkstudio.portal.dto.StudentWorkoutsResponse;
import com.mkstudio.security.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/student")
public class StudentPortalController {

    private final StudentPortalAuthService authService;
    private final StudentPortalService portalService;
    private final AuthCookieService authCookieService;
    private final ClientIpResolver clientIpResolver;

    public StudentPortalController(
            StudentPortalAuthService authService,
            StudentPortalService portalService,
            AuthCookieService authCookieService,
            ClientIpResolver clientIpResolver
    ) {
        this.authService = authService;
        this.portalService = portalService;
        this.authCookieService = authCookieService;
        this.clientIpResolver = clientIpResolver;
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

    @GetMapping("/workouts")
    public StudentWorkoutsResponse workouts(Authentication authentication) {
        return portalService.getWorkouts(authentication);
    }

    @PostMapping("/workouts/{planId}/completions")
    public ResponseEntity<StudentWorkoutCompletionResponse> completeWorkout(
            Authentication authentication,
            @PathVariable UUID planId,
            @Valid @RequestBody(required = false) CompleteWorkoutRequest request,
            HttpServletRequest httpRequest
    ) {
        StudentWorkoutCompletionResponse response = portalService.completeWorkout(
                authentication,
                planId,
                request,
                clientIpResolver.resolve(httpRequest),
                httpRequest.getHeader("User-Agent")
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/sessions")
    public StudentScheduleResponse sessions(Authentication authentication) {
        return portalService.getSchedule(authentication);
    }

    @PostMapping("/sessions/{sessionId}/request")
    public ResponseEntity<StudentSessionRequestResponse> requestSessionChange(
            Authentication authentication,
            @PathVariable UUID sessionId,
            @Valid @RequestBody StudentSessionChangeRequest request,
            HttpServletRequest httpRequest
    ) {
        StudentSessionRequestResponse response = portalService.requestSessionChange(
                authentication,
                sessionId,
                request,
                clientIpResolver.resolve(httpRequest),
                httpRequest.getHeader("User-Agent")
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/evolution")
    public StudentEvolutionResponse evolution(Authentication authentication) {
        return portalService.getEvolution(authentication);
    }

    @GetMapping("/billing")
    public StudentBillingResponse billing(Authentication authentication) {
        return portalService.getBilling(authentication);
    }
}
