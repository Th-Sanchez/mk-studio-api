package com.mkstudio.workout;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WorkoutExerciseRepository extends JpaRepository<WorkoutExercise, UUID> {

    Optional<WorkoutExercise> findByIdAndWorkoutPlanId(UUID id, UUID workoutPlanId);
}
