package com.mkstudio.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mkstudio.audit.AuditActor;
import com.mkstudio.common.ConflictException;
import com.mkstudio.common.ResourceNotFoundException;
import com.mkstudio.schedule.dto.CreateRecurringSessionsRequest;
import com.mkstudio.schedule.dto.CreateTrainingSessionRequest;
import com.mkstudio.schedule.dto.RecurringSessionsResponse;
import com.mkstudio.schedule.dto.StudentAttendanceSummaryResponse;
import com.mkstudio.schedule.dto.TrainingSessionResponse;
import com.mkstudio.schedule.dto.UpdateAttendanceRequest;
import com.mkstudio.student.Student;
import com.mkstudio.student.StudentRepository;
import com.mkstudio.user.User;
import com.mkstudio.user.UserRepository;
import com.mkstudio.user.UserRole;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TrainingSessionServiceTest {

    @Mock
    private TrainingSessionRepository sessionRepository;

    @Mock
    private StudentRepository studentRepository;

    @Mock
    private UserRepository userRepository;

    private TrainingSessionService sessionService;

    @BeforeEach
    void setUp() {
        sessionService = new TrainingSessionService(sessionRepository, studentRepository, userRepository);
    }

    @Test
    void createValidatesTimeOrderOverlapAndInstructor() {
        UUID studentId = UUID.randomUUID();
        UUID instructorId = UUID.randomUUID();
        Student student = buildStudent(studentId, "Maria Silva");
        User instructor = new User();
        instructor.setId(instructorId);
        instructor.setName("Camila Instrutora");
        instructor.setRole(UserRole.INSTRUCTOR);

        AuditActor actor = new AuditActor(UUID.randomUUID(), "admin@mkstudio.local", "Personal MK", null, null);
        when(studentRepository.findById(studentId)).thenReturn(Optional.of(student));

        assertThatThrownBy(() -> sessionService.create(new CreateTrainingSessionRequest(
                studentId,
                null,
                LocalDate.of(2026, 12, 15),
                LocalTime.of(9, 0),
                LocalTime.of(9, 0),
                null
        ), actor)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("posterior");

        when(sessionRepository.existsOverlappingActiveSession(
                studentId, LocalDate.of(2026, 12, 15), LocalTime.of(8, 0), LocalTime.of(9, 0), null
        )).thenReturn(true);

        assertThatThrownBy(() -> sessionService.create(new CreateTrainingSessionRequest(
                studentId,
                null,
                LocalDate.of(2026, 12, 15),
                LocalTime.of(8, 0),
                LocalTime.of(9, 0),
                null
        ), actor)).isInstanceOf(ConflictException.class);
        verify(sessionRepository, never()).save(any());

        when(sessionRepository.existsOverlappingActiveSession(
                studentId, LocalDate.of(2026, 12, 15), LocalTime.of(10, 0), LocalTime.of(11, 0), null
        )).thenReturn(false);
        when(userRepository.findById(instructorId)).thenReturn(Optional.of(instructor));
        when(sessionRepository.save(any(TrainingSession.class))).thenAnswer(inv -> {
            TrainingSession s = inv.getArgument(0);
            s.setId(UUID.randomUUID());
            return s;
        });

        TrainingSessionResponse created = sessionService.create(new CreateTrainingSessionRequest(
                studentId,
                instructorId,
                LocalDate.of(2026, 12, 15),
                LocalTime.of(10, 0),
                LocalTime.of(11, 0),
                "  Treino de inferiores  "
        ), actor);

        assertThat(created.studentFullName()).isEqualTo("Maria Silva");
        assertThat(created.instructorName()).isEqualTo("Camila Instrutora");
        assertThat(created.status()).isEqualTo(TrainingSessionStatus.SCHEDULED);
        assertThat(created.notes()).isEqualTo("Treino de inferiores");
    }

    @Test
    void updateAttendanceSetsAndClearsCheckedInAtAndCalculatesSummaryRate() {
        UUID studentId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        Student student = buildStudent(studentId, "João Santos");

        TrainingSession session = buildSession(sessionId, student, TrainingSessionStatus.SCHEDULED);
        when(sessionRepository.findWithStudentById(sessionId)).thenReturn(Optional.of(session));
        when(sessionRepository.save(session)).thenReturn(session);

        TrainingSessionResponse completed = sessionService.updateAttendance(
                sessionId,
                new UpdateAttendanceRequest(TrainingSessionStatus.COMPLETED, "Treino concluído")
        );
        assertThat(completed.status()).isEqualTo(TrainingSessionStatus.COMPLETED);
        assertThat(completed.checkedInAt()).isNotNull();
        assertThat(completed.notes()).isEqualTo("Treino concluído");

        TrainingSessionResponse missed = sessionService.updateAttendance(
                sessionId,
                new UpdateAttendanceRequest(TrainingSessionStatus.MISSED, null)
        );
        assertThat(missed.status()).isEqualTo(TrainingSessionStatus.MISSED);
        assertThat(missed.checkedInAt()).isNull();

        when(studentRepository.existsById(studentId)).thenReturn(true);
        when(sessionRepository.findAllByStudentIdOrderBySessionDateDescStartTimeDesc(studentId)).thenReturn(List.of(
                buildSession(UUID.randomUUID(), student, TrainingSessionStatus.COMPLETED),
                buildSession(UUID.randomUUID(), student, TrainingSessionStatus.COMPLETED),
                buildSession(UUID.randomUUID(), student, TrainingSessionStatus.MISSED),
                buildSession(UUID.randomUUID(), student, TrainingSessionStatus.SCHEDULED),
                buildSession(UUID.randomUUID(), student, TrainingSessionStatus.CANCELED)
        ));

        StudentAttendanceSummaryResponse summary = sessionService.getStudentAttendance(studentId);
        assertThat(summary.completedCount()).isEqualTo(2);
        assertThat(summary.missedCount()).isEqualTo(1);
        assertThat(summary.scheduledCount()).isEqualTo(1);
        assertThat(summary.canceledCount()).isEqualTo(1);
        assertThat(summary.attendanceRatePercent()).isEqualTo(66.7);
    }

    @Test
    void listRangeValidatesDateOrderAndMaxSpanAndMissingStudent() {
        assertThatThrownBy(() -> sessionService.listRange(
                LocalDate.of(2026, 12, 20),
                LocalDate.of(2026, 12, 10),
                null,
                null
        )).isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> sessionService.listRange(
                LocalDate.of(2026, 1, 1),
                LocalDate.of(2026, 6, 1),
                null,
                null
        )).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("93 dias");

        UUID missingId = UUID.randomUUID();
        when(studentRepository.existsById(missingId)).thenReturn(false);
        assertThatThrownBy(() -> sessionService.getStudentAttendance(missingId))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void createRecurringGeneratesSeriesHandlesConflictsAndSkipsWhenRequested() {
        UUID studentId = UUID.randomUUID();
        UUID instructorId = UUID.randomUUID();
        Student student = buildStudent(studentId, "Maria Silva");
        User instructor = new User();
        instructor.setId(instructorId);
        instructor.setName("Camila Instrutora");
        instructor.setRole(UserRole.INSTRUCTOR);
        AuditActor actor = new AuditActor(UUID.randomUUID(), "admin@mkstudio.local", "Personal MK", null, null);

        LocalDate startMonday = LocalDate.of(2026, 12, 14);
        LocalDate endRange = LocalDate.of(2027, 1, 8); // Friday of week 4
        LocalDate conflictDate = LocalDate.of(2026, 12, 16);

        when(studentRepository.findById(studentId)).thenReturn(Optional.of(student));
        when(userRepository.findById(instructorId)).thenReturn(Optional.of(instructor));
        when(sessionRepository.findOverlappingActiveDates(
                studentId, startMonday, endRange, LocalTime.of(8, 0), LocalTime.of(9, 0)
        )).thenReturn(List.of(conflictDate));

        CreateRecurringSessionsRequest failRequest = new CreateRecurringSessionsRequest(
                studentId,
                instructorId,
                startMonday,
                Set.of(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY),
                4,
                LocalTime.of(8, 0),
                LocalTime.of(9, 0),
                false,
                "Série hipertrofia"
        );

        assertThatThrownBy(() -> sessionService.createRecurring(failRequest, actor))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("16/12/2026");
        verify(sessionRepository, never()).saveAll(any());

        when(sessionRepository.saveAll(any())).thenAnswer(inv -> {
            List<TrainingSession> list = inv.getArgument(0);
            for (TrainingSession s : list) {
                s.setId(UUID.randomUUID());
            }
            return list;
        });

        CreateRecurringSessionsRequest skipRequest = new CreateRecurringSessionsRequest(
                studentId,
                instructorId,
                startMonday,
                Set.of(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY),
                4,
                LocalTime.of(8, 0),
                LocalTime.of(9, 0),
                true,
                "Série hipertrofia"
        );

        RecurringSessionsResponse created = sessionService.createRecurring(skipRequest, actor);
        assertThat(created.recurrenceGroupId()).isNotNull();
        assertThat(created.createdCount()).isEqualTo(11);
        assertThat(created.skippedCount()).isEqualTo(1);
        assertThat(created.skippedDates()).containsExactly(conflictDate);
        assertThat(created.sessions()).allSatisfy(s -> {
            assertThat(s.recurrenceGroupId()).isEqualTo(created.recurrenceGroupId());
            assertThat(s.instructorName()).isEqualTo("Camila Instrutora");
            assertThat(s.notes()).isEqualTo("Série hipertrofia");
        });

        // All-conflict case with skipConflicts=true throws 409
        when(sessionRepository.findOverlappingActiveDates(
                studentId, startMonday, startMonday, LocalTime.of(8, 0), LocalTime.of(9, 0)
        )).thenReturn(List.of(startMonday));
        CreateRecurringSessionsRequest allConflictRequest = new CreateRecurringSessionsRequest(
                studentId,
                instructorId,
                startMonday,
                Set.of(DayOfWeek.MONDAY),
                1,
                LocalTime.of(8, 0),
                LocalTime.of(9, 0),
                true,
                null
        );
        assertThatThrownBy(() -> sessionService.createRecurring(allConflictRequest, actor))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Todas as datas");
    }

    @Test
    void cancelFutureAndDeleteFuturePreserveCompletedSessions() {
        UUID studentId = UUID.randomUUID();
        UUID groupId = UUID.randomUUID();
        Student student = buildStudent(studentId, "Pedro Lima");

        TrainingSession pivot = buildSession(UUID.randomUUID(), student, TrainingSessionStatus.SCHEDULED);
        pivot.setRecurrenceGroupId(groupId);
        pivot.setSessionDate(LocalDate.of(2026, 12, 21));

        TrainingSession completedFuture = buildSession(UUID.randomUUID(), student, TrainingSessionStatus.COMPLETED);
        completedFuture.setRecurrenceGroupId(groupId);
        completedFuture.setSessionDate(LocalDate.of(2026, 12, 23));

        TrainingSession scheduledFuture = buildSession(UUID.randomUUID(), student, TrainingSessionStatus.SCHEDULED);
        scheduledFuture.setRecurrenceGroupId(groupId);
        scheduledFuture.setSessionDate(LocalDate.of(2026, 12, 28));

        when(sessionRepository.findWithStudentById(pivot.getId())).thenReturn(Optional.of(pivot));
        when(sessionRepository.findAllByRecurrenceGroupIdAndSessionDateGreaterThanEqualOrderBySessionDateAscStartTimeAsc(
                groupId, pivot.getSessionDate()
        )).thenReturn(List.of(pivot, completedFuture, scheduledFuture));
        when(sessionRepository.saveAll(any())).thenAnswer(inv -> inv.getArgument(0));

        TrainingSessionService.CancelSeriesResult cancelResult = sessionService.cancelFutureSeries(pivot.getId());
        assertThat(cancelResult.response().canceledCount()).isEqualTo(2);
        assertThat(pivot.getStatus()).isEqualTo(TrainingSessionStatus.CANCELED);
        assertThat(scheduledFuture.getStatus()).isEqualTo(TrainingSessionStatus.CANCELED);
        assertThat(completedFuture.getStatus()).isEqualTo(TrainingSessionStatus.COMPLETED);

        TrainingSessionService.DeleteSessionResult deleteResult = sessionService.delete(
                pivot.getId(),
                SessionMutationScope.FUTURE
        );
        assertThat(deleteResult.deletedCount()).isEqualTo(2);
        assertThat(deleteResult.recurrenceGroupId()).isEqualTo(groupId);
        verify(sessionRepository).deleteAll(List.of(pivot, scheduledFuture));
    }

    private static Student buildStudent(UUID id, String fullName) {
        Student student = new Student();
        student.setId(id);
        student.setFullName(fullName);
        student.setPhone("11987654321");
        return student;
    }

    private static TrainingSession buildSession(UUID id, Student student, TrainingSessionStatus status) {
        TrainingSession session = new TrainingSession();
        session.setId(id);
        session.setStudent(student);
        session.setSessionDate(LocalDate.of(2026, 12, 14));
        session.setStartTime(LocalTime.of(8, 0));
        session.setEndTime(LocalTime.of(9, 0));
        session.setStatus(status);
        return session;
    }
}
