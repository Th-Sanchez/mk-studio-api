package com.mkstudio.workout;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mkstudio.audit.AuditAction;
import com.mkstudio.audit.AuditActor;
import com.mkstudio.audit.AuditLogService;
import com.mkstudio.common.ResourceNotFoundException;
import com.mkstudio.student.Student;
import com.mkstudio.student.StudentRepository;
import com.mkstudio.workout.dto.WorkoutExerciseRequest;
import com.mkstudio.workout.dto.WorkoutPlanRequest;
import com.mkstudio.workout.dto.WorkoutPlanResponse;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class WorkoutServiceTest {

    @Mock
    private StudentRepository studentRepository;

    @Mock
    private WorkoutPlanRepository workoutPlanRepository;

    @Mock
    private WorkoutExerciseRepository workoutExerciseRepository;

    @Mock
    private WorkoutExerciseLogRepository workoutExerciseLogRepository;

    @Mock
    private AuditLogService auditLogService;

    @InjectMocks
    private WorkoutService workoutService;

    private final AuditActor actor = new AuditActor(
            UUID.randomUUID(),
            "admin@mkstudio.local",
            "Personal MK",
            "127.0.0.1",
            "JUnit"
    );

    @Test
    void resolveNextDivisionLabelPicksNextFreeLetterOrSuffix() {
        assertThat(WorkoutService.resolveNextDivisionLabel("A", Set.of("A"))).isEqualTo("B");
        assertThat(WorkoutService.resolveNextDivisionLabel("A", Set.of("A", "B"))).isEqualTo("C");
        assertThat(WorkoutService.resolveNextDivisionLabel("A", Set.of("A", "B", "C", "D", "E", "F")))
                .isEqualTo("A2");
    }

    @Test
    void createPlanNormalizesLabelAndRecordsAuditLog() {
        UUID studentId = UUID.randomUUID();
        Student student = new Student();
        student.setId(studentId);
        student.setFullName("Maria Silva");

        when(studentRepository.findById(studentId)).thenReturn(Optional.of(student));
        when(workoutPlanRepository
                .findAllByStudentIdOrderByActiveDescDisplayOrderAscDivisionLabelAscCreatedAtAsc(studentId))
                .thenReturn(List.of());
        when(workoutPlanRepository.save(any(WorkoutPlan.class))).thenAnswer(inv -> {
            WorkoutPlan p = inv.getArgument(0);
            p.setId(UUID.randomUUID());
            for (WorkoutExercise ex : p.getExercises()) {
                ex.setId(UUID.randomUUID());
            }
            return p;
        });

        WorkoutPlanRequest request = new WorkoutPlanRequest(
                " a ",
                "Superiores & Core",
                "Foco em postura",
                true,
                null,
                List.of(new WorkoutExerciseRequest(
                        null,
                        "Supino reto",
                        "Peito",
                        4,
                        "8-10",
                        new BigDecimal("40.00"),
                        90,
                        "Cadência controlada"
                ))
        );

        WorkoutPlanResponse response = workoutService.createPlan(studentId, request, actor);

        assertThat(response.divisionLabel()).isEqualTo("A");
        assertThat(response.title()).isEqualTo("Superiores & Core");
        assertThat(response.exercises()).hasSize(1);
        assertThat(response.exercises().getFirst().name()).isEqualTo("Supino reto");
        verify(auditLogService).record(
                eq(AuditAction.WORKOUT_PLAN_CREATED),
                eq(studentId),
                eq(null),
                eq(actor),
                any(String.class)
        );
    }

    @Test
    void updatePlanPreservesExistingExerciseIdsAndComputesLoadDelta() {
        UUID studentId = UUID.randomUUID();
        UUID planId = UUID.randomUUID();
        UUID existingExerciseId = UUID.randomUUID();

        Student student = new Student();
        student.setId(studentId);

        WorkoutPlan plan = new WorkoutPlan();
        plan.setId(planId);
        plan.setStudent(student);
        plan.setDivisionLabel("A");
        plan.setTitle("Original");

        WorkoutExercise existing = new WorkoutExercise();
        existing.setId(existingExerciseId);
        existing.setWorkoutPlan(plan);
        existing.setExerciseOrder(0);
        existing.setName("Agachamento livre");
        existing.setSetsCount(3);
        existing.setRepsTarget("10");
        plan.getExercises().add(existing);

        WorkoutExerciseLog newer = new WorkoutExerciseLog();
        newer.setId(UUID.randomUUID());
        newer.setStudent(student);
        newer.setWorkoutExercise(existing);
        newer.setPerformedDate(LocalDate.of(2026, 12, 20));
        newer.setLoadKg(new BigDecimal("45.00"));

        WorkoutExerciseLog older = new WorkoutExerciseLog();
        older.setId(UUID.randomUUID());
        older.setStudent(student);
        older.setWorkoutExercise(existing);
        older.setPerformedDate(LocalDate.of(2026, 12, 13));
        older.setLoadKg(new BigDecimal("40.00"));

        when(workoutPlanRepository.findByIdAndStudentId(planId, studentId)).thenReturn(Optional.of(plan));
        when(workoutPlanRepository.save(plan)).thenReturn(plan);
        when(workoutExerciseLogRepository
                .findAllByWorkoutExerciseIdInOrderByPerformedDateDescCreatedAtDesc(any()))
                .thenReturn(List.of(newer, older));

        WorkoutPlanRequest updateReq = new WorkoutPlanRequest(
                "A",
                "Atualizado",
                null,
                true,
                0,
                List.of(new WorkoutExerciseRequest(
                        existingExerciseId,
                        "Agachamento livre (barra)",
                        "Quadríceps",
                        4,
                        "8-10",
                        new BigDecimal("45.00"),
                        120,
                        null
                ))
        );

        WorkoutPlanResponse updated = workoutService.updatePlan(studentId, planId, updateReq, actor);

        assertThat(updated.exercises()).hasSize(1);
        assertThat(updated.exercises().getFirst().id()).isEqualTo(existingExerciseId);
        assertThat(updated.exercises().getFirst().latestLoadKg()).isEqualByComparingTo("45.00");
        assertThat(updated.exercises().getFirst().previousLoadKg()).isEqualByComparingTo("40.00");
        assertThat(updated.exercises().getFirst().loadDeltaKg()).isEqualByComparingTo("5.00");
        assertThat(updated.exercises().getFirst().logsCount()).isEqualTo(2);
    }

    @Test
    void operationsThrowNotFoundWhenPlanDoesNotBelongToStudent() {
        UUID studentId = UUID.randomUUID();
        UUID planId = UUID.randomUUID();

        when(workoutPlanRepository.findByIdAndStudentId(planId, studentId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> workoutService.deletePlan(studentId, planId, actor))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> workoutService.duplicatePlan(studentId, planId, actor))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> workoutService.listExerciseLogs(studentId, planId, UUID.randomUUID()))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
