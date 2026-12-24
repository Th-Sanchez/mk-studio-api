package com.mkstudio.portal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mkstudio.audit.AuditAction;
import com.mkstudio.audit.AuditLogService;
import com.mkstudio.billing.PaymentMethod;
import com.mkstudio.billing.PaymentStatus;
import com.mkstudio.billing.StudentPayment;
import com.mkstudio.billing.StudentPaymentRepository;
import com.mkstudio.common.ConflictException;
import com.mkstudio.common.ResourceNotFoundException;
import com.mkstudio.portal.dto.CompleteWorkoutRequest;
import com.mkstudio.portal.dto.StudentBillingResponse;
import com.mkstudio.portal.dto.StudentEvolutionResponse;
import com.mkstudio.portal.dto.StudentSessionChangeRequest;
import com.mkstudio.portal.dto.StudentSessionRequestResponse;
import com.mkstudio.portal.dto.StudentWorkoutCompletionResponse;
import com.mkstudio.schedule.TrainingSession;
import com.mkstudio.schedule.TrainingSessionRepository;
import com.mkstudio.schedule.TrainingSessionStatus;
import com.mkstudio.student.Student;
import com.mkstudio.student.StudentAnamnesis;
import com.mkstudio.student.StudentAnamnesisRepository;
import com.mkstudio.student.StudentStatus;
import com.mkstudio.workout.WorkoutExercise;
import com.mkstudio.workout.WorkoutPlan;
import com.mkstudio.workout.WorkoutPlanRepository;
import com.mkstudio.workout.WorkoutService;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.Authentication;

@ExtendWith(MockitoExtension.class)
class StudentPortalServiceTest {

    @Mock
    private StudentPortalPrincipalResolver principalResolver;

    @Mock
    private WorkoutService workoutService;

    @Mock
    private WorkoutPlanRepository workoutPlanRepository;

    @Mock
    private StudentWorkoutCompletionRepository workoutCompletionRepository;

    @Mock
    private TrainingSessionRepository trainingSessionRepository;

    @Mock
    private StudentSessionRequestRepository sessionRequestRepository;

    @Mock
    private StudentAnamnesisRepository anamnesisRepository;

    @Mock
    private StudentPaymentRepository paymentRepository;

    @Mock
    private AuditLogService auditLogService;

    @Mock
    private Authentication authentication;

    private StudentPortalService service;
    private Student student;

    @BeforeEach
    void setUp() {
        service = new StudentPortalService(
                principalResolver,
                workoutService,
                workoutPlanRepository,
                workoutCompletionRepository,
                trainingSessionRepository,
                sessionRequestRepository,
                anamnesisRepository,
                paymentRepository,
                auditLogService,
                12,
                "America/Sao_Paulo",
                "pix@mkstudio.com.br",
                "EMAIL",
                "MK STUDIO PERSONAL TRAINING",
                "PIRACAIA",
                "Apos o Pix, aguarde confirmacao."
        );
        student = new Student();
        student.setId(UUID.randomUUID());
        student.setFullName("Maria Aluna");
        student.setPhone("11987654321");
        student.setEmail("maria@exemplo.com");
        student.setStatus(StudentStatus.ACTIVE);
        when(principalResolver.resolveActiveStudent(authentication)).thenReturn(student);
    }

    @Test
    void completeWorkoutSupportsPartialAndFullAndRejectsForeignIds() {
        WorkoutPlan plan = new WorkoutPlan();
        plan.setId(UUID.randomUUID());
        plan.setStudent(student);
        plan.setDivisionLabel("A");
        plan.setTitle("Inferiores");

        WorkoutExercise ex1 = new WorkoutExercise();
        ex1.setId(UUID.randomUUID());
        WorkoutExercise ex2 = new WorkoutExercise();
        ex2.setId(UUID.randomUUID());
        plan.getExercises().addAll(List.of(ex1, ex2));

        when(workoutPlanRepository.findByIdAndStudentId(plan.getId(), student.getId()))
                .thenReturn(Optional.of(plan));
        when(workoutCompletionRepository.save(any(StudentWorkoutCompletion.class)))
                .thenAnswer(inv -> {
                    StudentWorkoutCompletion c = inv.getArgument(0);
                    c.setId(UUID.randomUUID());
                    c.setCompletedAt(Instant.now());
                    return c;
                });

        StudentWorkoutCompletionResponse partial = service.completeWorkout(
                authentication,
                plan.getId(),
                new CompleteWorkoutRequest(List.of(ex1.getId()), "Senti ótimo"),
                "127.0.0.1",
                "JUnit"
        );
        assertThat(partial.completedExercisesCount()).isEqualTo(1);
        assertThat(partial.totalExercisesCount()).isEqualTo(2);
        assertThat(partial.divisionLabel()).isEqualTo("A");
        verify(auditLogService).record(eq(AuditAction.STUDENT_WORKOUT_COMPLETED), eq(student.getId()), isNull(), any(), any());

        assertThatThrownBy(() -> service.completeWorkout(
                authentication,
                plan.getId(),
                new CompleteWorkoutRequest(List.of(UUID.randomUUID()), null),
                "127.0.0.1",
                "JUnit"
        )).isInstanceOf(IllegalArgumentException.class);

        UUID otherPlanId = UUID.randomUUID();
        when(workoutPlanRepository.findByIdAndStudentId(otherPlanId, student.getId()))
                .thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.completeWorkout(
                authentication,
                otherPlanId,
                new CompleteWorkoutRequest(List.of(), null),
                "127.0.0.1",
                "JUnit"
        )).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void requestSessionChangeRespectsNoticeWindowAndPreventsDuplicates() {
        ZoneId sp = ZoneId.of("America/Sao_Paulo");
        ZonedDateTime future = ZonedDateTime.now(sp).plusDays(2);
        TrainingSession futureSession = new TrainingSession();
        futureSession.setId(UUID.randomUUID());
        futureSession.setStudent(student);
        futureSession.setSessionDate(future.toLocalDate());
        futureSession.setStartTime(LocalTime.of(10, 0));
        futureSession.setEndTime(LocalTime.of(11, 0));
        futureSession.setStatus(TrainingSessionStatus.SCHEDULED);

        when(trainingSessionRepository.findByIdAndStudentId(futureSession.getId(), student.getId()))
                .thenReturn(Optional.of(futureSession));
        when(sessionRequestRepository.existsBySession_IdAndStudent_IdAndStatus(
                futureSession.getId(), student.getId(), StudentSessionRequestStatus.PENDING))
                .thenReturn(false);
        when(sessionRequestRepository.save(any(StudentSessionRequest.class)))
                .thenAnswer(inv -> {
                    StudentSessionRequest r = inv.getArgument(0);
                    r.setId(UUID.randomUUID());
                    r.setCreatedAt(Instant.now());
                    return r;
                });

        StudentSessionRequestResponse created = service.requestSessionChange(
                authentication,
                futureSession.getId(),
                new StudentSessionChangeRequest(
                        StudentSessionRequestType.RESCHEDULE,
                        "Consulta médica",
                        future.toLocalDate().plusDays(1),
                        "18:00"
                ),
                "127.0.0.1",
                "JUnit"
        );
        assertThat(created.status()).isEqualTo(StudentSessionRequestStatus.PENDING);
        assertThat(created.requestType()).isEqualTo(StudentSessionRequestType.RESCHEDULE);
        verify(auditLogService).record(
                eq(AuditAction.STUDENT_SESSION_CHANGE_REQUESTED),
                eq(student.getId()),
                isNull(),
                any(),
                any()
        );

        when(sessionRequestRepository.existsBySession_IdAndStudent_IdAndStatus(
                futureSession.getId(), student.getId(), StudentSessionRequestStatus.PENDING))
                .thenReturn(true);
        assertThatThrownBy(() -> service.requestSessionChange(
                authentication,
                futureSession.getId(),
                new StudentSessionChangeRequest(StudentSessionRequestType.ABSENCE_NOTICE, "Outro motivo", null, null),
                "127.0.0.1",
                "JUnit"
        )).isInstanceOf(ConflictException.class);

        ZonedDateTime soon = ZonedDateTime.now(sp).plusHours(2);
        TrainingSession soonSession = new TrainingSession();
        soonSession.setId(UUID.randomUUID());
        soonSession.setStudent(student);
        soonSession.setSessionDate(soon.toLocalDate());
        soonSession.setStartTime(soon.toLocalTime().withSecond(0).withNano(0));
        soonSession.setEndTime(soon.toLocalTime().plusHours(1).withSecond(0).withNano(0));
        soonSession.setStatus(TrainingSessionStatus.SCHEDULED);
        when(trainingSessionRepository.findByIdAndStudentId(soonSession.getId(), student.getId()))
                .thenReturn(Optional.of(soonSession));

        assertThatThrownBy(() -> service.requestSessionChange(
                authentication,
                soonSession.getId(),
                new StudentSessionChangeRequest(StudentSessionRequestType.ABSENCE_NOTICE, "Imprevisto", null, null),
                "127.0.0.1",
                "JUnit"
        )).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("prazo de antecedência");
    }

    @Test
    void getEvolutionComputesBmiAndIncludesPerimetryWithoutMedicalHistory() {
        StudentAnamnesis anamnesis = new StudentAnamnesis();
        anamnesis.setId(UUID.randomUUID());
        anamnesis.setWeightKg(new BigDecimal("80.0"));
        anamnesis.setHeightCm(new BigDecimal("180.0"));
        anamnesis.setWaistCm(new BigDecimal("82.5"));
        anamnesis.setCreatedAt(Instant.now());

        when(anamnesisRepository.findAllByStudentIdOrderByCreatedAtDesc(student.getId()))
                .thenReturn(List.of(anamnesis));

        StudentEvolutionResponse response = service.getEvolution(authentication);
        assertThat(response.assessments()).hasSize(1);
        assertThat(response.assessments().getFirst().bmi()).isEqualByComparingTo("24.7");
        assertThat(response.assessments().getFirst().perimetry()).isNotNull();
        assertThat(response.assessments().getFirst().perimetry().waistCm()).isEqualByComparingTo("82.5");
    }

    @Test
    void getBillingGeneratesValidPixBrCodeForPendingAndReceiptCodeForPaid() {
        StudentPayment pending = new StudentPayment();
        pending.setId(UUID.randomUUID());
        pending.setStudent(student);
        pending.setDescription("Mensalidade 12/2026");
        pending.setReferenceMonth("2026-12");
        pending.setAmountCents(45000);
        pending.setDueDate(LocalDate.now(ZoneId.of("America/Sao_Paulo")).plusDays(5));
        pending.setStatus(PaymentStatus.PENDING);

        StudentPayment paid = new StudentPayment();
        paid.setId(UUID.randomUUID());
        paid.setStudent(student);
        paid.setDescription("Mensalidade 11/2026");
        paid.setReferenceMonth("2026-11");
        paid.setAmountCents(45000);
        paid.setDueDate(LocalDate.now(ZoneId.of("America/Sao_Paulo")).minusDays(25));
        paid.setStatus(PaymentStatus.PAID);
        paid.setPaymentMethod(PaymentMethod.PIX);
        paid.setPaidAt(Instant.now());

        when(paymentRepository.findAllByStudentIdOrderByDueDateDescCreatedAtDesc(student.getId()))
                .thenReturn(List.of(pending, paid));

        StudentBillingResponse billing = service.getBilling(authentication);
        assertThat(billing.pendingCount()).isEqualTo(1);
        assertThat(billing.paidCount()).isEqualTo(1);
        assertThat(billing.pendingAmountCents()).isEqualTo(45000);

        String pixPayload = billing.payments().get(0).pixPayload();
        assertThat(pixPayload).startsWith("000201");
        assertThat(pixPayload).contains("br.gov.bcb.pix");
        assertThat(pixPayload).contains("5406450.00");
        String body = pixPayload.substring(0, pixPayload.length() - 4);
        String crc = pixPayload.substring(pixPayload.length() - 4);
        assertThat(crc).isEqualTo(PixBrCodeGenerator.crc16Ccitt(body));

        assertThat(billing.payments().get(1).pixPayload()).isNull();
        assertThat(billing.payments().get(1).receiptCode()).startsWith("MK-");
    }
}
