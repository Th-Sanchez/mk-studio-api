package com.mkstudio.workout;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WorkoutPlanRepository extends JpaRepository<WorkoutPlan, UUID> {

    List<WorkoutPlan> findAllByStudentIdOrderByActiveDescDisplayOrderAscDivisionLabelAscCreatedAtAsc(
            UUID studentId
    );

    Optional<WorkoutPlan> findByIdAndStudentId(UUID id, UUID studentId);
}
