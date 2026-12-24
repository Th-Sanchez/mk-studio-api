package com.mkstudio.workout;

import com.mkstudio.audit.AuditActor;
import com.mkstudio.security.ClientIpResolver;
import com.mkstudio.workout.dto.WorkoutExerciseLogRequest;
import com.mkstudio.workout.dto.WorkoutExerciseLogResponse;
import com.mkstudio.workout.dto.WorkoutPlanRequest;
import com.mkstudio.workout.dto.WorkoutPlanResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/students/{studentId}/workouts")
public class AdminWorkoutController {

    private final WorkoutService workoutService;
    private final ClientIpResolver clientIpResolver;

    public AdminWorkoutController(
            WorkoutService workoutService,
            ClientIpResolver clientIpResolver
    ) {
        this.workoutService = workoutService;
        this.clientIpResolver = clientIpResolver;
    }

    @GetMapping
    public List<WorkoutPlanResponse> listPlans(@PathVariable UUID studentId) {
        return workoutService.listPlans(studentId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public WorkoutPlanResponse createPlan(
            @PathVariable UUID studentId,
            @Valid @RequestBody WorkoutPlanRequest request,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        return workoutService.createPlan(studentId, request, actor(authentication, httpRequest));
    }

    @PutMapping("/{planId}")
    public WorkoutPlanResponse updatePlan(
            @PathVariable UUID studentId,
            @PathVariable UUID planId,
            @Valid @RequestBody WorkoutPlanRequest request,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        return workoutService.updatePlan(studentId, planId, request, actor(authentication, httpRequest));
    }

    @PostMapping("/{planId}/duplicate")
    @ResponseStatus(HttpStatus.CREATED)
    public WorkoutPlanResponse duplicatePlan(
            @PathVariable UUID studentId,
            @PathVariable UUID planId,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        return workoutService.duplicatePlan(studentId, planId, actor(authentication, httpRequest));
    }

    @DeleteMapping("/{planId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deletePlan(
            @PathVariable UUID studentId,
            @PathVariable UUID planId,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        workoutService.deletePlan(studentId, planId, actor(authentication, httpRequest));
    }

    @GetMapping("/{planId}/exercises/{exerciseId}/logs")
    public List<WorkoutExerciseLogResponse> listExerciseLogs(
            @PathVariable UUID studentId,
            @PathVariable UUID planId,
            @PathVariable UUID exerciseId
    ) {
        return workoutService.listExerciseLogs(studentId, planId, exerciseId);
    }

    @PostMapping("/{planId}/exercises/{exerciseId}/logs")
    @ResponseStatus(HttpStatus.CREATED)
    public WorkoutExerciseLogResponse logExerciseLoad(
            @PathVariable UUID studentId,
            @PathVariable UUID planId,
            @PathVariable UUID exerciseId,
            @Valid @RequestBody WorkoutExerciseLogRequest request,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        return workoutService.logExerciseLoad(
                studentId,
                planId,
                exerciseId,
                request,
                actor(authentication, httpRequest)
        );
    }

    @DeleteMapping("/{planId}/exercises/{exerciseId}/logs/{logId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteExerciseLoadLog(
            @PathVariable UUID studentId,
            @PathVariable UUID planId,
            @PathVariable UUID exerciseId,
            @PathVariable UUID logId
    ) {
        workoutService.deleteExerciseLoadLog(studentId, planId, exerciseId, logId);
    }

    private AuditActor actor(Authentication authentication, HttpServletRequest request) {
        return AuditActor.from(
                authentication,
                clientIpResolver.resolve(request),
                request.getHeader("User-Agent")
        );
    }
}
