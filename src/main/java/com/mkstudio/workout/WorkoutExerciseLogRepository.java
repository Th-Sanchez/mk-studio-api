package com.mkstudio.workout;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WorkoutExerciseLogRepository extends JpaRepository<WorkoutExerciseLog, UUID> {

    List<WorkoutExerciseLog> findAllByWorkoutExerciseIdInOrderByPerformedDateDescCreatedAtDesc(
            Collection<UUID> exerciseIds
    );

    List<WorkoutExerciseLog> findAllByWorkoutExerciseIdOrderByPerformedDateDescCreatedAtDesc(
            UUID workoutExerciseId
    );

    Optional<WorkoutExerciseLog> findByIdAndWorkoutExerciseIdAndStudentId(
            UUID id,
            UUID workoutExerciseId,
            UUID studentId
    );
}
