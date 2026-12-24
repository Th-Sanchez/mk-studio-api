package com.mkstudio.schedule;

import com.mkstudio.audit.AuditActor;
import com.mkstudio.common.ConflictException;
import com.mkstudio.common.NormalizationUtils;
import com.mkstudio.common.ResourceNotFoundException;
import com.mkstudio.credits.SessionCreditService;
import com.mkstudio.schedule.dto.CreateRecurringSessionsRequest;
import com.mkstudio.schedule.dto.CreateTrainingSessionRequest;
import com.mkstudio.schedule.dto.RecurringSessionsResponse;
import com.mkstudio.schedule.dto.SeriesCancellationResponse;
import com.mkstudio.schedule.dto.StudentAttendanceSummaryResponse;
import com.mkstudio.schedule.dto.TrainingSessionResponse;
import com.mkstudio.schedule.dto.UpdateAttendanceRequest;
import com.mkstudio.schedule.dto.UpdateTrainingSessionRequest;
import com.mkstudio.student.Student;
import com.mkstudio.student.StudentRepository;
import com.mkstudio.user.User;
import com.mkstudio.user.UserRepository;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TrainingSessionService {

    private static final long MAX_RANGE_DAYS = 93L;
    private static final DateTimeFormatter DATE_BR_FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    public record CancelSeriesResult(UUID studentId, SeriesCancellationResponse response) {
    }

    public record DeleteSessionResult(UUID studentId, UUID recurrenceGroupId, int deletedCount) {
    }

    private record ResolvedInstructor(UUID id, String name) {
    }

    private final TrainingSessionRepository sessionRepository;
    private final StudentRepository studentRepository;
    private final UserRepository userRepository;
    private final SessionCreditService sessionCreditService;

    @Autowired
    public TrainingSessionService(
            TrainingSessionRepository sessionRepository,
            StudentRepository studentRepository,
            UserRepository userRepository,
            SessionCreditService sessionCreditService
    ) {
        this.sessionRepository = sessionRepository;
        this.studentRepository = studentRepository;
        this.userRepository = userRepository;
        this.sessionCreditService = sessionCreditService;
    }

    public TrainingSessionService(
            TrainingSessionRepository sessionRepository,
            StudentRepository studentRepository,
            UserRepository userRepository
    ) {
        this(sessionRepository, studentRepository, userRepository, null);
    }

    @Transactional(readOnly = true)
    public List<TrainingSessionResponse> listRange(
            LocalDate from,
            LocalDate to,
            UUID studentId,
            TrainingSessionStatus status
    ) {
        LocalDate effectiveFrom = from;
        LocalDate effectiveTo = to;
        if (effectiveFrom == null && effectiveTo == null) {
            LocalDate today = LocalDate.now();
            effectiveFrom = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            effectiveTo = effectiveFrom.plusDays(6);
        } else if (effectiveFrom == null) {
            effectiveFrom = effectiveTo.minusDays(6);
        } else if (effectiveTo == null) {
            effectiveTo = effectiveFrom.plusDays(6);
        }

        if (effectiveTo.isBefore(effectiveFrom)) {
            throw new IllegalArgumentException("A data final deve ser igual ou posterior à data inicial.");
        }
        if (ChronoUnit.DAYS.between(effectiveFrom, effectiveTo) > MAX_RANGE_DAYS) {
            throw new IllegalArgumentException("O intervalo máximo da agenda é de 93 dias.");
        }

        return sessionRepository
                .findAllBySessionDateBetweenOrderBySessionDateAscStartTimeAsc(effectiveFrom, effectiveTo)
                .stream()
                .filter(s -> studentId == null || s.getStudent().getId().equals(studentId))
                .filter(s -> status == null || s.getStatus() == status)
                .map(TrainingSessionResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public StudentAttendanceSummaryResponse getStudentAttendance(UUID studentId) {
        if (!studentRepository.existsById(studentId)) {
            throw new ResourceNotFoundException("Aluno não encontrado.");
        }

        List<TrainingSession> sessions = sessionRepository
                .findAllByStudentIdOrderBySessionDateDescStartTimeDesc(studentId);

        long scheduledCount = 0;
        long completedCount = 0;
        long missedCount = 0;
        long canceledCount = 0;

        for (TrainingSession session : sessions) {
            switch (session.getStatus()) {
                case SCHEDULED -> scheduledCount++;
                case COMPLETED -> completedCount++;
                case MISSED -> missedCount++;
                case CANCELED -> canceledCount++;
            }
        }

        long attendedDenominator = completedCount + missedCount;
        double attendanceRatePercent = attendedDenominator == 0
                ? 0.0
                : Math.round((completedCount * 1000.0) / attendedDenominator) / 10.0;

        return new StudentAttendanceSummaryResponse(
                scheduledCount,
                completedCount,
                missedCount,
                canceledCount,
                attendanceRatePercent,
                sessions.stream().map(TrainingSessionResponse::from).toList()
        );
    }

    @Transactional
    public TrainingSessionResponse create(CreateTrainingSessionRequest request, AuditActor actor) {
        Student student = studentRepository.findById(request.studentId())
                .orElseThrow(() -> new ResourceNotFoundException("Aluno não encontrado."));

        validateTimeOrder(request.startTime(), request.endTime());

        if (sessionRepository.existsOverlappingActiveSession(
                student.getId(),
                request.sessionDate(),
                request.startTime(),
                request.endTime(),
                null
        )) {
            throw new ConflictException("Este aluno já possui uma sessão agendada nesse horário.");
        }

        TrainingSession session = new TrainingSession();
        session.setStudent(student);
        applyInstructor(session, request.instructorId(), actor);
        session.setSessionDate(request.sessionDate());
        session.setStartTime(request.startTime());
        session.setEndTime(request.endTime());
        session.setStatus(TrainingSessionStatus.SCHEDULED);
        session.setNotes(NormalizationUtils.trimToNull(request.notes()));
        if (actor != null) {
            session.setCreatedByUserId(actor.userId());
            session.setCreatedByName(resolveActorDisplayName(actor));
        }

        return TrainingSessionResponse.from(sessionRepository.save(session));
    }

    @Transactional
    public RecurringSessionsResponse createRecurring(CreateRecurringSessionsRequest request, AuditActor actor) {
        Student student = studentRepository.findById(request.studentId())
                .orElseThrow(() -> new ResourceNotFoundException("Aluno não encontrado."));

        validateTimeOrder(request.startTime(), request.endTime());

        LocalDate endDate = request.startDate().plusWeeks(request.weeks()).minusDays(1);
        List<LocalDate> candidateDates = new ArrayList<>();
        for (LocalDate date = request.startDate(); !date.isAfter(endDate); date = date.plusDays(1)) {
            if (request.daysOfWeek().contains(date.getDayOfWeek())) {
                candidateDates.add(date);
            }
        }
        if (candidateDates.isEmpty()) {
            throw new IllegalArgumentException(
                    "Nenhuma data corresponde aos dias da semana selecionados no período informado."
            );
        }

        List<LocalDate> overlappingDates = sessionRepository.findOverlappingActiveDates(
                student.getId(),
                candidateDates.getFirst(),
                candidateDates.getLast(),
                request.startTime(),
                request.endTime()
        );
        Set<LocalDate> overlappingSet = new HashSet<>(overlappingDates);
        List<LocalDate> conflictingDates = candidateDates.stream()
                .filter(overlappingSet::contains)
                .toList();

        boolean skipConflicts = Boolean.TRUE.equals(request.skipConflicts());
        List<LocalDate> datesToCreate = candidateDates;
        if (!conflictingDates.isEmpty()) {
            if (!skipConflicts) {
                String formatted = conflictingDates.stream()
                        .map(DATE_BR_FORMATTER::format)
                        .collect(Collectors.joining(", "));
                throw new ConflictException(
                        "Conflito de horário nas datas: " + formatted
                                + ". Ajuste os horários ou marque a opção para pular conflitos."
                );
            }
            Set<LocalDate> conflictSet = new HashSet<>(conflictingDates);
            datesToCreate = candidateDates.stream()
                    .filter(date -> !conflictSet.contains(date))
                    .toList();
            if (datesToCreate.isEmpty()) {
                throw new ConflictException(
                        "Todas as datas selecionadas já possuem sessões conflitantes neste horário."
                );
            }
        }

        ResolvedInstructor resolvedInstructor = resolveInstructor(request.instructorId(), actor);
        UUID recurrenceGroupId = UUID.randomUUID();
        String trimmedNotes = NormalizationUtils.trimToNull(request.notes());
        String creatorName = actor != null ? resolveActorDisplayName(actor) : null;
        UUID creatorId = actor != null ? actor.userId() : null;

        List<TrainingSession> toCreate = new ArrayList<>(datesToCreate.size());
        for (LocalDate date : datesToCreate) {
            TrainingSession session = new TrainingSession();
            session.setStudent(student);
            session.setRecurrenceGroupId(recurrenceGroupId);
            if (resolvedInstructor != null) {
                session.setInstructorId(resolvedInstructor.id());
                session.setInstructorName(resolvedInstructor.name());
            }
            session.setSessionDate(date);
            session.setStartTime(request.startTime());
            session.setEndTime(request.endTime());
            session.setStatus(TrainingSessionStatus.SCHEDULED);
            session.setNotes(trimmedNotes);
            session.setCreatedByUserId(creatorId);
            session.setCreatedByName(creatorName);
            toCreate.add(session);
        }

        List<TrainingSessionResponse> saved = sessionRepository.saveAll(toCreate).stream()
                .map(TrainingSessionResponse::from)
                .toList();

        return new RecurringSessionsResponse(
                recurrenceGroupId,
                saved.size(),
                conflictingDates.size(),
                conflictingDates,
                saved
        );
    }

    @Transactional
    public CancelSeriesResult cancelFutureSeries(UUID sessionId) {
        TrainingSession session = sessionRepository.findWithStudentById(sessionId)
                .orElseThrow(() -> new ResourceNotFoundException("Sessão não encontrada."));
        UUID studentId = session.getStudent().getId();
        UUID recurrenceGroupId = session.getRecurrenceGroupId();

        List<TrainingSession> targets;
        if (recurrenceGroupId == null) {
            targets = session.getStatus() != TrainingSessionStatus.COMPLETED
                    ? List.of(session)
                    : List.of();
        } else {
            targets = sessionRepository
                    .findAllByRecurrenceGroupIdAndSessionDateGreaterThanEqualOrderBySessionDateAscStartTimeAsc(
                            recurrenceGroupId,
                            session.getSessionDate()
                    )
                    .stream()
                    .filter(s -> s.getStatus() == TrainingSessionStatus.SCHEDULED
                            || (s.getId().equals(sessionId) && s.getStatus() != TrainingSessionStatus.COMPLETED))
                    .toList();
        }

        if (targets.isEmpty()) {
            return new CancelSeriesResult(
                    studentId,
                    new SeriesCancellationResponse(recurrenceGroupId, 0, List.of())
            );
        }

        for (TrainingSession target : targets) {
            target.setStatus(TrainingSessionStatus.CANCELED);
            target.setCheckedInAt(null);
        }

        List<TrainingSessionResponse> updated = sessionRepository.saveAll(targets).stream()
                .map(TrainingSessionResponse::from)
                .toList();

        return new CancelSeriesResult(
                studentId,
                new SeriesCancellationResponse(recurrenceGroupId, updated.size(), updated)
        );
    }

    @Transactional
    public TrainingSessionResponse update(UUID sessionId, UpdateTrainingSessionRequest request) {
        TrainingSession session = sessionRepository.findWithStudentById(sessionId)
                .orElseThrow(() -> new ResourceNotFoundException("Sessão não encontrada."));

        validateTimeOrder(request.startTime(), request.endTime());

        if (session.getStatus() != TrainingSessionStatus.CANCELED
                && sessionRepository.existsOverlappingActiveSession(
                session.getStudent().getId(),
                request.sessionDate(),
                request.startTime(),
                request.endTime(),
                session.getId()
        )) {
            throw new ConflictException("Este aluno já possui uma sessão agendada nesse horário.");
        }

        if (request.instructorId() != null) {
            User instructor = userRepository.findById(request.instructorId())
                    .orElseThrow(() -> new ResourceNotFoundException("Instrutor não encontrado."));
            session.setInstructorId(instructor.getId());
            session.setInstructorName(instructor.getName());
        }

        session.setSessionDate(request.sessionDate());
        session.setStartTime(request.startTime());
        session.setEndTime(request.endTime());
        session.setNotes(NormalizationUtils.trimToNull(request.notes()));

        return TrainingSessionResponse.from(sessionRepository.save(session));
    }

    @Transactional
    public TrainingSessionResponse updateAttendance(UUID sessionId, UpdateAttendanceRequest request) {
        return updateAttendance(sessionId, request, null);
    }

    @Transactional
    public TrainingSessionResponse updateAttendance(
            UUID sessionId,
            UpdateAttendanceRequest request,
            AuditActor actor
    ) {
        TrainingSession session = sessionRepository.findWithStudentById(sessionId)
                .orElseThrow(() -> new ResourceNotFoundException("Sessão não encontrada."));

        TrainingSessionStatus previousStatus = session.getStatus();
        session.setStatus(request.status());
        session.setCheckedInAt(request.status() == TrainingSessionStatus.COMPLETED ? Instant.now() : null);
        if (request.notes() != null) {
            session.setNotes(NormalizationUtils.trimToNull(request.notes()));
        }

        TrainingSession saved = sessionRepository.save(session);
        if (sessionCreditService != null) {
            sessionCreditService.handleAttendanceTransition(saved, previousStatus, request.status(), actor);
        }
        return TrainingSessionResponse.from(saved);
    }

    @Transactional
    public UUID delete(UUID sessionId) {
        return delete(sessionId, SessionMutationScope.SINGLE).studentId();
    }

    @Transactional
    public DeleteSessionResult delete(UUID sessionId, SessionMutationScope scope) {
        TrainingSession session = sessionRepository.findWithStudentById(sessionId)
                .orElseThrow(() -> new ResourceNotFoundException("Sessão não encontrada."));
        UUID studentId = session.getStudent().getId();
        UUID recurrenceGroupId = session.getRecurrenceGroupId();

        if (scope != SessionMutationScope.FUTURE || recurrenceGroupId == null) {
            sessionRepository.delete(session);
            return new DeleteSessionResult(studentId, recurrenceGroupId, 1);
        }

        List<TrainingSession> toDelete = sessionRepository
                .findAllByRecurrenceGroupIdAndSessionDateGreaterThanEqualOrderBySessionDateAscStartTimeAsc(
                        recurrenceGroupId,
                        session.getSessionDate()
                )
                .stream()
                .filter(s -> s.getId().equals(sessionId) || s.getStatus() != TrainingSessionStatus.COMPLETED)
                .toList();

        sessionRepository.deleteAll(toDelete);
        return new DeleteSessionResult(studentId, recurrenceGroupId, toDelete.size());
    }

    private ResolvedInstructor resolveInstructor(UUID instructorId, AuditActor actor) {
        if (instructorId != null) {
            User instructor = userRepository.findById(instructorId)
                    .orElseThrow(() -> new ResourceNotFoundException("Instrutor não encontrado."));
            return new ResolvedInstructor(instructor.getId(), instructor.getName());
        }
        if (actor != null) {
            return new ResolvedInstructor(actor.userId(), resolveActorDisplayName(actor));
        }
        return null;
    }

    private void applyInstructor(TrainingSession session, UUID instructorId, AuditActor actor) {
        ResolvedInstructor resolved = resolveInstructor(instructorId, actor);
        if (resolved != null) {
            session.setInstructorId(resolved.id());
            session.setInstructorName(resolved.name());
        }
    }

    private static void validateTimeOrder(LocalTime startTime, LocalTime endTime) {
        if (startTime == null || endTime == null || !endTime.isAfter(startTime)) {
            throw new IllegalArgumentException("O horário de término deve ser posterior ao horário de início.");
        }
    }

    private static String resolveActorDisplayName(AuditActor actor) {
        if (actor.name() != null && !actor.name().isBlank()) {
            return actor.name().trim();
        }
        if (actor.email() != null && !actor.email().isBlank()) {
            return actor.email().trim();
        }
        return "Personal";
    }
}
