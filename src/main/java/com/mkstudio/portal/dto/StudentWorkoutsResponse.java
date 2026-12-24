package com.mkstudio.portal.dto;

import com.mkstudio.workout.dto.WorkoutPlanResponse;
import java.util.List;

public record StudentWorkoutsResponse(
        List<WorkoutPlanResponse> plans,
        List<StudentWorkoutCompletionResponse> recentCompletions
) {
}
