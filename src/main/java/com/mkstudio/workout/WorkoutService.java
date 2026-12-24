package com.mkstudio.workout;

import com.mkstudio.audit.AuditAction;
import com.mkstudio.audit.AuditActor;
import com.mkstudio.audit.AuditLogService;
import com.mkstudio.common.NormalizationUtils;
import com.mkstudio.common.ResourceNotFoundException;
import com.mkstudio.student.Student;
import com.mkstudio.student.StudentRepository;
import com.mkstudio.workout.dto.WorkoutExerciseLogRequest;
import com.mkstudio.workout.dto.WorkoutExerciseLogResponse;
import com.mkstudio.workout.dto.WorkoutExerciseRequest;
import com.mkstudio.workout.dto.WorkoutExerciseResponse;
import com.mkstudio.workout.dto.WorkoutPlanRequest;
import com.mkstudio.workout.dto.WorkoutPlanResponse;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WorkoutService {

    private static final int MAX_CREATOR_NAME_LENGTH = 120;
    private static final int MAX_DIVISION_LABEL_LENGTH = 16;
    private static final List<String> DEFAULT_DIVISION_LABELS = List.of("A", "B", "C", "D", "E", "F");

    private final StudentRepository studentRepository;
    private final WorkoutPlanRepository workoutPlanRepository;
    private final WorkoutExerciseRepository workoutExerciseRepository;
    private final WorkoutExerciseLogRepository workoutExerciseLogRepository;
    private final AuditLogService auditLogService;

    public WorkoutService(
            StudentRepository studentRepository,
            WorkoutPlanRepository workoutPlanRepository,
            WorkoutExerciseRepository workoutExerciseRepository,
            WorkoutExerciseLogRepository workoutExerciseLogRepository,
            AuditLogService auditLogService
    ) {
        this.studentRepository = studentRepository;
        this.workoutPlanRepository = workoutPlanRepository;
        this.workoutExerciseRepository = workoutExerciseRepository;
        this.workoutExerciseLogRepository = workoutExerciseLogRepository;
        this.auditLogService = auditLogService;
    }

    @Transactional(readOnly = true)
    public List<WorkoutPlanResponse> listPlans(UUID studentId) {
        ensureStudentExists(studentId);
        List<WorkoutPlan> plans = workoutPlanRepository
                .findAllByStudentIdOrderByActiveDescDisplayOrderAscDivisionLabelAscCreatedAtAsc(studentId);
        return toResponses(plans);
    }

    @Transactional
    public WorkoutPlanResponse createPlan(UUID studentId, WorkoutPlanRequest request, AuditActor actor) {
        Student student = studentRepository.findById(studentId)
                .orElseThrow(() -> new ResourceNotFoundException("Aluno não encontrado."));

        List<WorkoutPlan> existingPlans = workoutPlanRepository
                .findAllByStudentIdOrderByActiveDescDisplayOrderAscDivisionLabelAscCreatedAtAsc(studentId);

        WorkoutPlan plan = new WorkoutPlan();
        plan.setStudent(student);
        plan.setDivisionLabel(normalizeDivisionLabel(request.divisionLabel()));
        plan.setTitle(requireTrimmed(request.title(), "Informe o título do treino."));
        plan.setGoalNotes(NormalizationUtils.trimToNull(request.goalNotes()));
        plan.setActive(request.active() == null || request.active());
        plan.setDisplayOrder(request.displayOrder() != null ? request.displayOrder() : existingPlans.size());

        if (actor != null) {
            plan.setCreatedByUserId(actor.userId());
            plan.setCreatedByName(resolveActorName(actor));
        }

        for (int i = 0; i < request.exercises().size(); i++) {
            WorkoutExerciseRequest exReq = request.exercises().get(i);
            WorkoutExercise exercise = buildNewExercise(plan, exReq, i);
            plan.getExercises().add(exercise);
        }

        WorkoutPlan saved = workoutPlanRepository.save(plan);
        auditLogService.record(
                AuditAction.WORKOUT_PLAN_CREATED,
                studentId,
                null,
                actor,
                "planId=" + saved.getId() + "; division=" + saved.getDivisionLabel()
                        + "; exercises=" + saved.getExercises().size()
        );
        return toResponse(saved, Map.of());
    }

    @Transactional
    public WorkoutPlanResponse updatePlan(
            UUID studentId,
            UUID planId,
            WorkoutPlanRequest request,
            AuditActor actor
    ) {
        WorkoutPlan plan = workoutPlanRepository.findByIdAndStudentId(planId, studentId)
                .orElseThrow(() -> new ResourceNotFoundException("Divisão de treino não encontrada para este aluno."));

        plan.setDivisionLabel(normalizeDivisionLabel(request.divisionLabel()));
        plan.setTitle(requireTrimmed(request.title(), "Informe o título do treino."));
        plan.setGoalNotes(NormalizationUtils.trimToNull(request.goalNotes()));
        if (request.active() != null) {
            plan.setActive(request.active());
        }
        if (request.displayOrder() != null) {
            plan.setDisplayOrder(request.displayOrder());
        }

        // Preserve existing WorkoutExercise entities matched by id so their load logs remain intact.
        Map<UUID, WorkoutExercise> existingById = new HashMap<>();
        for (WorkoutExercise existing : plan.getExercises()) {
            existingById.put(existing.getId(), existing);
        }

        Set<UUID> retainedIds = new HashSet<>();
        List<WorkoutExercise> nextExercises = new ArrayList<>();

        for (int i = 0; i < request.exercises().size(); i++) {
            WorkoutExerciseRequest exReq = request.exercises().get(i);
            if (exReq.id() != null && existingById.containsKey(exReq.id())) {
                WorkoutExercise existing = existingById.get(exReq.id());
                applyExerciseFields(existing, exReq, i);
                retainedIds.add(existing.getId());
                nextExercises.add(existing);
            } else {
                WorkoutExercise created = buildNewExercise(plan, exReq, i);
                nextExercises.add(created);
            }
        }

        plan.getExercises().removeIf(ex -> ex.getId() != null && !retainedIds.contains(ex.getId()));
        for (WorkoutExercise candidate : nextExercises) {
            if (!plan.getExercises().contains(candidate)) {
                plan.getExercises().add(candidate);
            }
        }

        WorkoutPlan saved = workoutPlanRepository.save(plan);
        auditLogService.record(
                AuditAction.WORKOUT_PLAN_UPDATED,
                studentId,
                null,
                actor,
                "planId=" + saved.getId() + "; division=" + saved.getDivisionLabel()
                        + "; exercises=" + saved.getExercises().size()
        );
        return toResponses(List.of(saved)).getFirst();
    }

    @Transactional
    public WorkoutPlanResponse duplicatePlan(UUID studentId, UUID planId, AuditActor actor) {
        WorkoutPlan source = workoutPlanRepository.findByIdAndStudentId(planId, studentId)
                .orElseThrow(() -> new ResourceNotFoundException("Divisão de treino não encontrada para este aluno."));

        List<WorkoutPlan> existingPlans = workoutPlanRepository
                .findAllByStudentIdOrderByActiveDescDisplayOrderAscDivisionLabelAscCreatedAtAsc(studentId);
        Set<String> usedLabels = new HashSet<>();
        for (WorkoutPlan p : existingPlans) {
            usedLabels.add(p.getDivisionLabel().toUpperCase(Locale.ROOT));
        }
        String nextLabel = resolveNextDivisionLabel(source.getDivisionLabel(), usedLabels);

        WorkoutPlan copy = new WorkoutPlan();
        copy.setStudent(source.getStudent());
        copy.setDivisionLabel(nextLabel);
        copy.setTitle(truncate(source.getTitle() + " (Cópia)", 120));
        copy.setGoalNotes(source.getGoalNotes());
        copy.setActive(true);
        copy.setDisplayOrder(existingPlans.size());

        if (actor != null) {
            copy.setCreatedByUserId(actor.userId());
            copy.setCreatedByName(resolveActorName(actor));
        }

        for (int i = 0; i < source.getExercises().size(); i++) {
            WorkoutExercise srcEx = source.getExercises().get(i);
            WorkoutExercise cloned = new WorkoutExercise();
            cloned.setWorkoutPlan(copy);
            cloned.setExerciseOrder(i);
            cloned.setName(srcEx.getName());
            cloned.setMuscleGroup(srcEx.getMuscleGroup());
            cloned.setSetsCount(srcEx.getSetsCount());
            cloned.setRepsTarget(srcEx.getRepsTarget());
            cloned.setTargetLoadKg(srcEx.getTargetLoadKg());
            cloned.setRestSeconds(srcEx.getRestSeconds());
            cloned.setNotes(srcEx.getNotes());
            copy.getExercises().add(cloned);
        }

        WorkoutPlan saved = workoutPlanRepository.save(copy);
        auditLogService.record(
                AuditAction.WORKOUT_PLAN_CREATED,
                studentId,
                null,
                actor,
                "planId=" + saved.getId() + "; division=" + saved.getDivisionLabel()
                        + "; duplicatedFrom=" + source.getId()
        );
        return toResponse(saved, Map.of());
    }

    @Transactional
    public void deletePlan(UUID studentId, UUID planId, AuditActor actor) {
        WorkoutPlan plan = workoutPlanRepository.findByIdAndStudentId(planId, studentId)
                .orElseThrow(() -> new ResourceNotFoundException("Divisão de treino não encontrada para este aluno."));
        workoutPlanRepository.delete(plan);
        auditLogService.record(
                AuditAction.WORKOUT_PLAN_DELETED,
                studentId,
                null,
                actor,
                "planId=" + planId + "; division=" + plan.getDivisionLabel()
        );
    }

    @Transactional(readOnly = true)
    public List<WorkoutExerciseLogResponse> listExerciseLogs(UUID studentId, UUID planId, UUID exerciseId) {
        WorkoutPlan plan = workoutPlanRepository.findByIdAndStudentId(planId, studentId)
                .orElseThrow(() -> new ResourceNotFoundException("Divisão de treino não encontrada para este aluno."));
        WorkoutExercise exercise = workoutExerciseRepository.findByIdAndWorkoutPlanId(exerciseId, plan.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Exercício não encontrado nesta divisão."));

        return workoutExerciseLogRepository
                .findAllByWorkoutExerciseIdOrderByPerformedDateDescCreatedAtDesc(exercise.getId())
                .stream()
                .map(log -> WorkoutExerciseLogResponse.from(log, exercise.getName(), plan.getDivisionLabel()))
                .toList();
    }

    @Transactional
    public WorkoutExerciseLogResponse logExerciseLoad(
            UUID studentId,
            UUID planId,
            UUID exerciseId,
            WorkoutExerciseLogRequest request,
            AuditActor actor
    ) {
        WorkoutPlan plan = workoutPlanRepository.findByIdAndStudentId(planId, studentId)
                .orElseThrow(() -> new ResourceNotFoundException("Divisão de treino não encontrada para este aluno."));
        WorkoutExercise exercise = workoutExerciseRepository.findByIdAndWorkoutPlanId(exerciseId, plan.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Exercício não encontrado nesta divisão."));

        WorkoutExerciseLog log = new WorkoutExerciseLog();
        log.setStudent(plan.getStudent());
        log.setWorkoutExercise(exercise);
        log.setPerformedDate(request.performedDate());
        log.setSetsCompleted(request.setsCompleted());
        log.setRepsPerformed(NormalizationUtils.trimToNull(request.repsPerformed()));
        log.setLoadKg(request.loadKg());
        log.setNotes(NormalizationUtils.trimToNull(request.notes()));

        if (actor != null) {
            log.setRecordedByUserId(actor.userId());
            log.setRecordedByName(resolveActorName(actor));
        }

        WorkoutExerciseLog saved = workoutExerciseLogRepository.save(log);
        auditLogService.record(
                AuditAction.WORKOUT_LOAD_LOGGED,
                studentId,
                null,
                actor,
                "planId=" + planId + "; exerciseId=" + exerciseId + "; loadKg=" + saved.getLoadKg()
        );
        return WorkoutExerciseLogResponse.from(saved, exercise.getName(), plan.getDivisionLabel());
    }

    @Transactional
    public void deleteExerciseLoadLog(UUID studentId, UUID planId, UUID exerciseId, UUID logId) {
        WorkoutPlan plan = workoutPlanRepository.findByIdAndStudentId(planId, studentId)
                .orElseThrow(() -> new ResourceNotFoundException("Divisão de treino não encontrada para este aluno."));
        WorkoutExercise exercise = workoutExerciseRepository.findByIdAndWorkoutPlanId(exerciseId, plan.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Exercício não encontrado nesta divisão."));
        WorkoutExerciseLog log = workoutExerciseLogRepository
                .findByIdAndWorkoutExerciseIdAndStudentId(logId, exercise.getId(), studentId)
                .orElseThrow(() -> new ResourceNotFoundException("Registro de carga não encontrado."));

        workoutExerciseLogRepository.delete(log);
    }

    private List<WorkoutPlanResponse> toResponses(List<WorkoutPlan> plans) {
        List<UUID> exerciseIds = new ArrayList<>();
        for (WorkoutPlan plan : plans) {
            for (WorkoutExercise exercise : plan.getExercises()) {
                exerciseIds.add(exercise.getId());
            }
        }

        Map<UUID, List<WorkoutExerciseLog>> logsByExerciseId = new HashMap<>();
        if (!exerciseIds.isEmpty()) {
            List<WorkoutExerciseLog> allLogs = workoutExerciseLogRepository
                    .findAllByWorkoutExerciseIdInOrderByPerformedDateDescCreatedAtDesc(exerciseIds);
            for (WorkoutExerciseLog log : allLogs) {
                logsByExerciseId
                        .computeIfAbsent(log.getWorkoutExercise().getId(), ignored -> new ArrayList<>())
                        .add(log);
            }
        }

        return plans.stream()
                .map(plan -> toResponse(plan, logsByExerciseId))
                .toList();
    }

    private WorkoutPlanResponse toResponse(
            WorkoutPlan plan,
            Map<UUID, List<WorkoutExerciseLog>> logsByExerciseId
    ) {
        List<WorkoutExerciseResponse> exerciseResponses = plan.getExercises().stream()
                .sorted((a, b) -> Integer.compare(a.getExerciseOrder(), b.getExerciseOrder()))
                .map(ex -> {
                    List<WorkoutExerciseLog> logs = logsByExerciseId.getOrDefault(ex.getId(), List.of());
                    BigDecimal latestLoadKg = logs.isEmpty() ? null : logs.get(0).getLoadKg();
                    LocalDate latestDate = logs.isEmpty() ? null : logs.get(0).getPerformedDate();
                    BigDecimal previousLoadKg = logs.size() > 1 ? logs.get(1).getLoadKg() : null;
                    BigDecimal loadDeltaKg = (latestLoadKg != null && previousLoadKg != null)
                            ? latestLoadKg.subtract(previousLoadKg)
                            : null;

                    return new WorkoutExerciseResponse(
                            ex.getId(),
                            ex.getExerciseOrder(),
                            ex.getName(),
                            ex.getMuscleGroup(),
                            ex.getSetsCount(),
                            ex.getRepsTarget(),
                            ex.getTargetLoadKg(),
                            ex.getRestSeconds(),
                            ex.getNotes(),
                            latestLoadKg,
                            latestDate,
                            previousLoadKg,
                            loadDeltaKg,
                            logs.size()
                    );
                })
                .toList();

        return new WorkoutPlanResponse(
                plan.getId(),
                plan.getStudent().getId(),
                plan.getDivisionLabel(),
                plan.getTitle(),
                plan.getGoalNotes(),
                plan.isActive(),
                plan.getDisplayOrder(),
                plan.getCreatedByName(),
                plan.getCreatedAt(),
                plan.getUpdatedAt(),
                exerciseResponses
        );
    }

    private WorkoutExercise buildNewExercise(WorkoutPlan plan, WorkoutExerciseRequest req, int order) {
        WorkoutExercise exercise = new WorkoutExercise();
        exercise.setWorkoutPlan(plan);
        applyExerciseFields(exercise, req, order);
        return exercise;
    }

    private void applyExerciseFields(WorkoutExercise exercise, WorkoutExerciseRequest req, int order) {
        exercise.setExerciseOrder(order);
        exercise.setName(requireTrimmed(req.name(), "Informe o nome do exercício."));
        exercise.setMuscleGroup(NormalizationUtils.trimToNull(req.muscleGroup()));
        exercise.setSetsCount(req.setsCount());
        exercise.setRepsTarget(requireTrimmed(req.repsTarget(), "Informe a faixa de repetições."));
        exercise.setTargetLoadKg(req.targetLoadKg());
        exercise.setRestSeconds(req.restSeconds());
        exercise.setNotes(NormalizationUtils.trimToNull(req.notes()));
    }

    static String resolveNextDivisionLabel(String sourceLabel, Set<String> usedUpperLabels) {
        for (String candidate : DEFAULT_DIVISION_LABELS) {
            if (!usedUpperLabels.contains(candidate)) {
                return candidate;
            }
        }
        String base = normalizeDivisionLabel(sourceLabel);
        for (int suffix = 2; suffix < 100; suffix++) {
            String candidate = truncate(base + suffix, MAX_DIVISION_LABEL_LENGTH);
            if (!usedUpperLabels.contains(candidate.toUpperCase(Locale.ROOT))) {
                return candidate;
            }
        }
        return truncate(base + "X", MAX_DIVISION_LABEL_LENGTH);
    }

    private static String normalizeDivisionLabel(String raw) {
        String trimmed = requireTrimmed(raw, "Informe o rótulo da divisão (ex.: A, B, C).");
        return truncate(trimmed.toUpperCase(Locale.ROOT), MAX_DIVISION_LABEL_LENGTH);
    }

    private void ensureStudentExists(UUID studentId) {
        if (!studentRepository.existsById(studentId)) {
            throw new ResourceNotFoundException("Aluno não encontrado.");
        }
    }

    private static String resolveActorName(AuditActor actor) {
        String name = NormalizationUtils.trimToNull(actor.name());
        if (name == null) {
            name = NormalizationUtils.trimToNull(actor.email());
        }
        return truncate(name, MAX_CREATOR_NAME_LENGTH);
    }

    private static String requireTrimmed(String raw, String message) {
        String trimmed = NormalizationUtils.trimToNull(raw);
        if (trimmed == null) {
            throw new IllegalArgumentException(message);
        }
        return trimmed;
    }

    private static String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
    }
}
