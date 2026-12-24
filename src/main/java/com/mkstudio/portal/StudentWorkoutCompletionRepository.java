package com.mkstudio.portal;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StudentWorkoutCompletionRepository extends JpaRepository<StudentWorkoutCompletion, UUID> {

    @EntityGraph(attributePaths = "workoutPlan")
    List<StudentWorkoutCompletion> findTop20ByStudent_IdOrderByCompletedDateDescCompletedAtDesc(UUID studentId);
}
