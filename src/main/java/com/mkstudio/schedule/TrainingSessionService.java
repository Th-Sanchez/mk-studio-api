package com.mkstudio.schedule;

import com.mkstudio.audit.AuditActor;
import com.mkstudio.common.ConflictException;
import com.mkstudio.common.NormalizationUtils;
import com.mkstudio.common.ResourceNotFoundException;
import com.mkstudio.schedule.dto.CreateTrainingSessionRequest;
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
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TrainingSessionService {

    private static final long MAX_RANGE_DAYS = 93L;

    private final TrainingSessionRepository sessionRepository;
    private final StudentRepository studentRepository;
    private final UserRepository userRepository;

    public TrainingSessionService(
            TrainingSessionRepository sessionRepository,
            StudentRepository studentRepository,
            UserRepository userRepository
    ) {
        this.sessionRepository = sessionRepository;
        this.studentRepository = studentRepository;
        this.userRepository = userRepository;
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
        TrainingSession session = sessionRepository.findWithStudentById(sessionId)
                .orElseThrow(() -> new ResourceNotFoundException("Sessão não encontrada."));

        session.setStatus(request.status());
        session.setCheckedInAt(request.status() == TrainingSessionStatus.COMPLETED ? Instant.now() : null);
        if (request.notes() != null) {
            session.setNotes(NormalizationUtils.trimToNull(request.notes()));
        }

        return TrainingSessionResponse.from(sessionRepository.save(session));
    }

    @Transactional
    public UUID delete(UUID sessionId) {
        TrainingSession session = sessionRepository.findWithStudentById(sessionId)
                .orElseThrow(() -> new ResourceNotFoundException("Sessão não encontrada."));
        UUID studentId = session.getStudent().getId();
        sessionRepository.delete(session);
        return studentId;
    }

    private void applyInstructor(TrainingSession session, UUID instructorId, AuditActor actor) {
        if (instructorId != null) {
            User instructor = userRepository.findById(instructorId)
                    .orElseThrow(() -> new ResourceNotFoundException("Instrutor não encontrado."));
            session.setInstructorId(instructor.getId());
            session.setInstructorName(instructor.getName());
            return;
        }
        if (actor != null) {
            session.setInstructorId(actor.userId());
            session.setInstructorName(resolveActorDisplayName(actor));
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
