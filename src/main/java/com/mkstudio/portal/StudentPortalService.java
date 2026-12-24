package com.mkstudio.portal;

import com.mkstudio.audit.AuditAction;
import com.mkstudio.audit.AuditActor;
import com.mkstudio.audit.AuditLogService;
import com.mkstudio.billing.PaymentStatus;
import com.mkstudio.billing.StudentPayment;
import com.mkstudio.billing.StudentPaymentRepository;
import com.mkstudio.billing.pix.PixKeyQrCodeService;
import com.mkstudio.billing.pix.PixQrCodeRenderer;
import com.mkstudio.billing.pix.StudioPixSettingsResponse;
import com.mkstudio.common.ConflictException;
import com.mkstudio.common.NormalizationUtils;
import com.mkstudio.common.ResourceNotFoundException;
import com.mkstudio.portal.dto.CompleteWorkoutRequest;
import com.mkstudio.portal.dto.StudentBillingResponse;
import com.mkstudio.portal.dto.StudentEvolutionItemResponse;
import com.mkstudio.portal.dto.StudentEvolutionResponse;
import com.mkstudio.portal.dto.StudentPixInfoResponse;
import com.mkstudio.portal.dto.StudentPortalPaymentResponse;
import com.mkstudio.portal.dto.StudentPortalSessionItem;
import com.mkstudio.portal.dto.StudentScheduleResponse;
import com.mkstudio.portal.dto.StudentSessionChangeRequest;
import com.mkstudio.portal.dto.StudentSessionRequestResponse;
import com.mkstudio.portal.dto.StudentWorkoutCompletionResponse;
import com.mkstudio.portal.dto.StudentWorkoutsResponse;
import com.mkstudio.schedule.TrainingSession;
import com.mkstudio.schedule.TrainingSessionRepository;
import com.mkstudio.schedule.TrainingSessionStatus;
import com.mkstudio.settings.StudioSettingsService;
import com.mkstudio.student.Student;
import com.mkstudio.student.StudentAnamnesis;
import com.mkstudio.student.StudentAnamnesisRepository;
import com.mkstudio.student.dto.BodyPerimetryDto;
import com.mkstudio.workout.WorkoutExercise;
import com.mkstudio.workout.WorkoutPlan;
import com.mkstudio.workout.WorkoutPlanRepository;
import com.mkstudio.workout.WorkoutService;
import com.mkstudio.workout.dto.WorkoutPlanResponse;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StudentPortalService {

    private static final int MAX_RECENT_SESSIONS = 15;

    private final StudentPortalPrincipalResolver principalResolver;
    private final WorkoutService workoutService;
    private final WorkoutPlanRepository workoutPlanRepository;
    private final StudentWorkoutCompletionRepository workoutCompletionRepository;
    private final TrainingSessionRepository trainingSessionRepository;
    private final StudentSessionRequestRepository sessionRequestRepository;
    private final StudentAnamnesisRepository anamnesisRepository;
    private final StudentPaymentRepository paymentRepository;
    private final AuditLogService auditLogService;
    private final int sessionNoticeHours;
    private final ZoneId zoneId;
    private final PixKeyQrCodeService pixKeyQrCodeService;
    private final StudioSettingsService studioSettingsService;
    private final StudentPixInfoResponse fallbackPixInfo;

    @Autowired
    public StudentPortalService(
            StudentPortalPrincipalResolver principalResolver,
            WorkoutService workoutService,
            WorkoutPlanRepository workoutPlanRepository,
            StudentWorkoutCompletionRepository workoutCompletionRepository,
            TrainingSessionRepository trainingSessionRepository,
            StudentSessionRequestRepository sessionRequestRepository,
            StudentAnamnesisRepository anamnesisRepository,
            StudentPaymentRepository paymentRepository,
            AuditLogService auditLogService,
            PixKeyQrCodeService pixKeyQrCodeService,
            ObjectProvider<StudioSettingsService> studioSettingsServiceProvider,
            @Value("${app.portal.session-notice-hours:12}") int sessionNoticeHours,
            @Value("${app.portal.timezone:America/Sao_Paulo}") String timezone,
            @Value("${app.portal.pix.key:pix@mkstudio.com.br}") String pixKey,
            @Value("${app.portal.pix.key-type:EMAIL}") String pixKeyType,
            @Value("${app.portal.pix.recipient-name:MK STUDIO PERSONAL TRAINING}") String pixRecipientName,
            @Value("${app.portal.pix.city:PIRACAIA}") String pixCity,
            @Value("${app.portal.pix.instructions:Após realizar o Pix, envie o comprovante ao estúdio para confirmação.}") String pixInstructions
    ) {
        this.principalResolver = principalResolver;
        this.workoutService = workoutService;
        this.workoutPlanRepository = workoutPlanRepository;
        this.workoutCompletionRepository = workoutCompletionRepository;
        this.trainingSessionRepository = trainingSessionRepository;
        this.sessionRequestRepository = sessionRequestRepository;
        this.anamnesisRepository = anamnesisRepository;
        this.paymentRepository = paymentRepository;
        this.auditLogService = auditLogService;
        this.pixKeyQrCodeService = pixKeyQrCodeService;
        this.studioSettingsService = studioSettingsServiceProvider != null
                ? studioSettingsServiceProvider.getIfAvailable()
                : null;
        this.sessionNoticeHours = Math.max(0, sessionNoticeHours);
        this.zoneId = resolveZoneId(timezone);
        this.fallbackPixInfo = new StudentPixInfoResponse(
                pixKey == null ? "" : pixKey.trim(),
                pixKeyType == null ? "EMAIL" : pixKeyType.trim().toUpperCase(Locale.ROOT),
                pixRecipientName == null ? "MK STUDIO PERSONAL TRAINING" : pixRecipientName.trim(),
                pixCity == null ? "PIRACAIA" : pixCity.trim(),
                pixInstructions == null ? "" : pixInstructions.trim()
        );
    }

    StudentPortalService(
            StudentPortalPrincipalResolver principalResolver,
            WorkoutService workoutService,
            WorkoutPlanRepository workoutPlanRepository,
            StudentWorkoutCompletionRepository workoutCompletionRepository,
            TrainingSessionRepository trainingSessionRepository,
            StudentSessionRequestRepository sessionRequestRepository,
            StudentAnamnesisRepository anamnesisRepository,
            StudentPaymentRepository paymentRepository,
            AuditLogService auditLogService,
            int sessionNoticeHours,
            String timezone,
            String pixKey,
            String pixKeyType,
            String pixRecipientName,
            String pixCity,
            String pixInstructions
    ) {
        this(
                principalResolver,
                workoutService,
                workoutPlanRepository,
                workoutCompletionRepository,
                trainingSessionRepository,
                sessionRequestRepository,
                anamnesisRepository,
                paymentRepository,
                auditLogService,
                null,
                null,
                sessionNoticeHours,
                timezone,
                pixKey,
                pixKeyType,
                pixRecipientName,
                pixCity,
                pixInstructions
        );
    }

    private int effectiveSessionNoticeHours() {
        return studioSettingsService != null
                ? studioSettingsService.getCancellationNoticeHours()
                : sessionNoticeHours;
    }

    @Transactional(readOnly = true)
    public StudentWorkoutsResponse getWorkouts(Authentication authentication) {
        Student student = principalResolver.resolveActiveStudent(authentication);
        List<WorkoutPlanResponse> activePlans = workoutService.listPlans(student.getId()).stream()
                .filter(WorkoutPlanResponse::active)
                .toList();

        List<StudentWorkoutCompletionResponse> recentCompletions = workoutCompletionRepository
                .findTop20ByStudent_IdOrderByCompletedDateDescCompletedAtDesc(student.getId())
                .stream()
                .map(StudentPortalService::toCompletionResponse)
                .toList();

        return new StudentWorkoutsResponse(activePlans, recentCompletions);
    }

    @Transactional
    public StudentWorkoutCompletionResponse completeWorkout(
            Authentication authentication,
            UUID planId,
            CompleteWorkoutRequest request,
            String ip,
            String userAgent
    ) {
        Student student = principalResolver.resolveActiveStudent(authentication);
        WorkoutPlan plan = workoutPlanRepository.findByIdAndStudentId(planId, student.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Divisão de treino não encontrada."));

        Set<UUID> validExerciseIds = plan.getExercises().stream()
                .map(WorkoutExercise::getId)
                .collect(Collectors.toSet());

        List<UUID> requestedIds = (request != null && request.completedExerciseIds() != null)
                ? request.completedExerciseIds().stream().distinct().toList()
                : List.of();

        List<UUID> resolvedIds;
        if (requestedIds.isEmpty()) {
            resolvedIds = new ArrayList<>(validExerciseIds);
        } else {
            for (UUID exerciseId : requestedIds) {
                if (!validExerciseIds.contains(exerciseId)) {
                    throw new IllegalArgumentException("Exercício inválido para esta divisão de treino.");
                }
            }
            resolvedIds = requestedIds;
        }

        StudentWorkoutCompletion completion = new StudentWorkoutCompletion();
        completion.setStudent(student);
        completion.setWorkoutPlan(plan);
        completion.setCompletedDate(LocalDate.now(zoneId));
        completion.setCompletedExerciseIds(
                resolvedIds.stream().map(UUID::toString).collect(Collectors.joining(","))
        );
        completion.setCompletedExercisesCount(resolvedIds.size());
        completion.setTotalExercisesCount(validExerciseIds.size());
        completion.setNotes(request != null ? NormalizationUtils.trimToNull(request.notes()) : null);

        StudentWorkoutCompletion saved = workoutCompletionRepository.save(completion);
        auditLogService.record(
                AuditAction.STUDENT_WORKOUT_COMPLETED,
                student.getId(),
                null,
                studentActor(student, ip, userAgent),
                "planId=" + plan.getId() + "; division=" + plan.getDivisionLabel()
                        + "; exercises=" + resolvedIds.size() + "/" + validExerciseIds.size()
        );
        return toCompletionResponse(saved);
    }

    @Transactional(readOnly = true)
    public StudentScheduleResponse getSchedule(Authentication authentication) {
        Student student = principalResolver.resolveActiveStudent(authentication);
        List<TrainingSession> sessions = trainingSessionRepository
                .findAllByStudentIdOrderBySessionDateDescStartTimeDesc(student.getId());
        List<StudentSessionRequest> requests = sessionRequestRepository
                .findAllByStudent_IdOrderByCreatedAtDesc(student.getId());

        Map<UUID, StudentSessionRequest> latestRequestBySessionId = new HashMap<>();
        for (StudentSessionRequest req : requests) {
            latestRequestBySessionId.putIfAbsent(req.getSession().getId(), req);
        }

        Instant now = Instant.now();
        int scheduledCount = 0;
        int completedCount = 0;
        int missedCount = 0;
        List<StudentPortalSessionItem> upcoming = new ArrayList<>();
        List<StudentPortalSessionItem> recent = new ArrayList<>();

        for (TrainingSession session : sessions) {
            switch (session.getStatus()) {
                case SCHEDULED -> scheduledCount++;
                case COMPLETED -> completedCount++;
                case MISSED -> missedCount++;
                case CANCELED -> {
                    // Canceladas não entram na taxa de frequência
                }
            }

            Instant noticeDeadline = computeNoticeDeadline(session);
            Instant sessionEnd = ZonedDateTime.of(session.getSessionDate(), session.getEndTime(), zoneId).toInstant();
            StudentSessionRequest activeReqEntity = latestRequestBySessionId.get(session.getId());
            StudentSessionRequestResponse activeReq = activeReqEntity != null
                    ? StudentSessionRequestResponse.from(activeReqEntity)
                    : null;

            boolean canRequestChange = session.getStatus() == TrainingSessionStatus.SCHEDULED
                    && now.isBefore(noticeDeadline)
                    && (activeReq == null || activeReq.status() != StudentSessionRequestStatus.PENDING);

            StudentPortalSessionItem item = new StudentPortalSessionItem(
                    session.getId(),
                    session.getSessionDate(),
                    session.getStartTime(),
                    session.getEndTime(),
                    session.getStatus(),
                    session.getInstructorName(),
                    session.getNotes(),
                    canRequestChange,
                    noticeDeadline,
                    activeReq
            );

            if (session.getStatus() == TrainingSessionStatus.SCHEDULED && !sessionEnd.isBefore(now)) {
                upcoming.add(item);
            } else if (recent.size() < MAX_RECENT_SESSIONS) {
                recent.add(item);
            }
        }

        upcoming.sort(Comparator
                .comparing(StudentPortalSessionItem::sessionDate)
                .thenComparing(StudentPortalSessionItem::startTime));

        int totalResolved = completedCount + missedCount;
        int attendanceRatePercent = totalResolved == 0
                ? 0
                : (int) Math.round((completedCount * 100.0) / totalResolved);

        return new StudentScheduleResponse(
                effectiveSessionNoticeHours(),
                scheduledCount,
                completedCount,
                missedCount,
                attendanceRatePercent,
                upcoming,
                recent
        );
    }

    @Transactional
    public StudentSessionRequestResponse requestSessionChange(
            Authentication authentication,
            UUID sessionId,
            StudentSessionChangeRequest request,
            String ip,
            String userAgent
    ) {
        Student student = principalResolver.resolveActiveStudent(authentication);
        TrainingSession session = trainingSessionRepository.findByIdAndStudentId(sessionId, student.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Sessão não encontrada."));

        if (session.getStatus() != TrainingSessionStatus.SCHEDULED) {
            throw new IllegalArgumentException(
                    "Só é possível avisar falta ou solicitar remarcação para sessões agendadas."
            );
        }

        Instant noticeDeadline = computeNoticeDeadline(session);
        if (!Instant.now().isBefore(noticeDeadline)) {
            throw new IllegalArgumentException(
                    "O prazo de antecedência de " + effectiveSessionNoticeHours()
                            + "h para avisar falta ou solicitar remarcação já foi encerrado. Entre em contato diretamente com o estúdio."
            );
        }

        if (sessionRequestRepository.existsBySession_IdAndStudent_IdAndStatus(
                session.getId(), student.getId(), StudentSessionRequestStatus.PENDING)) {
            throw new ConflictException("Já existe uma solicitação pendente para esta sessão.");
        }

        String reason = NormalizationUtils.trimToNull(request.reason());
        if (reason == null) {
            throw new IllegalArgumentException("Informe o motivo ou observação.");
        }

        StudentSessionRequest entity = new StudentSessionRequest();
        entity.setSession(session);
        entity.setStudent(student);
        entity.setRequestType(request.requestType());
        entity.setStatus(StudentSessionRequestStatus.PENDING);
        entity.setReason(reason);
        entity.setPreferredDate(request.preferredDate());
        entity.setPreferredTime(NormalizationUtils.trimToNull(request.preferredTime()));

        StudentSessionRequest saved = sessionRequestRepository.save(entity);
        auditLogService.record(
                AuditAction.STUDENT_SESSION_CHANGE_REQUESTED,
                student.getId(),
                null,
                studentActor(student, ip, userAgent),
                "sessionId=" + sessionId + "; type=" + request.requestType().name()
        );
        return StudentSessionRequestResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public StudentEvolutionResponse getEvolution(Authentication authentication) {
        Student student = principalResolver.resolveActiveStudent(authentication);
        List<StudentAnamnesis> anamneses = anamnesisRepository
                .findAllByStudentIdOrderByCreatedAtDesc(student.getId());

        List<StudentEvolutionItemResponse> items = anamneses.stream()
                .map(StudentPortalService::toEvolutionItem)
                .toList();
        return new StudentEvolutionResponse(items);
    }

    @Transactional(readOnly = true)
    public StudentBillingResponse getBilling(Authentication authentication) {
        Student student = principalResolver.resolveActiveStudent(authentication);
        List<StudentPayment> payments = paymentRepository
                .findAllByStudentIdOrderByDueDateDescCreatedAtDesc(student.getId());

        StudentPixInfoResponse pixInfo = resolvePixInfo();
        LocalDate today = LocalDate.now(zoneId);
        int pendingCount = 0;
        int overdueCount = 0;
        int paidCount = 0;
        int pendingAmountCents = 0;

        List<StudentPortalPaymentResponse> mapped = new ArrayList<>(payments.size());
        for (StudentPayment payment : payments) {
            boolean isPending = payment.getStatus() == PaymentStatus.PENDING;
            boolean isOverdue = isPending && payment.getDueDate() != null && payment.getDueDate().isBefore(today);

            if (isPending) {
                pendingCount++;
                pendingAmountCents += payment.getAmountCents();
                if (isOverdue) {
                    overdueCount++;
                }
            } else if (payment.getStatus() == PaymentStatus.PAID) {
                paidCount++;
            }

            String idCompact = payment.getId().toString().replace("-", "").toUpperCase(Locale.ROOT);
            String pixPayload = null;
            String pixQrCodeDataUrl = null;
            if (isPending) {
                if (payment.getPixCopyPaste() != null && !payment.getPixCopyPaste().isBlank()) {
                    pixPayload = payment.getPixCopyPaste();
                    pixQrCodeDataUrl = (payment.getPixQrCodeDataUrl() != null && !payment.getPixQrCodeDataUrl().isBlank())
                            ? payment.getPixQrCodeDataUrl()
                            : PixQrCodeRenderer.toSvgDataUrl(pixPayload);
                } else {
                    pixPayload = PixBrCodeGenerator.generate(
                            pixInfo.pixKey(),
                            pixInfo.recipientName(),
                            pixInfo.city(),
                            payment.getAmountCents(),
                            "MK" + idCompact.substring(0, Math.min(12, idCompact.length()))
                    );
                    pixQrCodeDataUrl = PixQrCodeRenderer.toSvgDataUrl(pixPayload);
                }
            }

            String receiptCode = payment.getStatus() == PaymentStatus.PAID
                    ? "MK-" + idCompact.substring(0, Math.min(8, idCompact.length()))
                    : null;

            mapped.add(new StudentPortalPaymentResponse(
                    payment.getId(),
                    payment.getDescription(),
                    payment.getReferenceMonth(),
                    payment.getAmountCents(),
                    payment.getDueDate(),
                    payment.getStatus(),
                    isOverdue,
                    payment.getPaidAt(),
                    payment.getPaymentMethod(),
                    receiptCode,
                    pixPayload,
                    pixQrCodeDataUrl
            ));
        }

        return new StudentBillingResponse(
                student.getPlanName(),
                student.getMonthlyFeeCents(),
                student.getBillingDueDay(),
                pixInfo,
                pendingCount,
                overdueCount,
                paidCount,
                pendingAmountCents,
                mapped
        );
    }

    private StudentPixInfoResponse resolvePixInfo() {
        if (pixKeyQrCodeService == null) {
            return fallbackPixInfo;
        }
        StudioPixSettingsResponse s = pixKeyQrCodeService.getSettings();
        return new StudentPixInfoResponse(
                s.pixKey(),
                s.pixKeyType(),
                s.recipientName(),
                s.city(),
                s.instructions()
        );
    }

    private Instant computeNoticeDeadline(TrainingSession session) {
        return ZonedDateTime.of(session.getSessionDate(), session.getStartTime(), zoneId)
                .minusHours(effectiveSessionNoticeHours())
                .toInstant();
    }

    private static StudentEvolutionItemResponse toEvolutionItem(StudentAnamnesis a) {
        BigDecimal bmi = null;
        if (a.getWeightKg() != null && a.getHeightCm() != null && a.getHeightCm().compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal heightMeters = a.getHeightCm().divide(BigDecimal.valueOf(100), 4, RoundingMode.HALF_UP);
            bmi = a.getWeightKg()
                    .divide(heightMeters.multiply(heightMeters), 1, RoundingMode.HALF_UP);
        }

        BodyPerimetryDto perimetry = new BodyPerimetryDto(
                a.getChestCm(),
                a.getWaistCm(),
                a.getAbdomenCm(),
                a.getHipCm(),
                a.getRightArmCm(),
                a.getLeftArmCm(),
                a.getRightThighCm(),
                a.getLeftThighCm(),
                a.getCalfCm()
        );

        return new StudentEvolutionItemResponse(
                a.getId(),
                a.getCreatedAt(),
                a.getWeightKg(),
                a.getHeightCm(),
                bmi,
                a.getBodyFatPercentage(),
                a.getMuscleMassKg(),
                a.getBloodPressure(),
                a.getRestingHeartRate() != null ? a.getRestingHeartRate().intValue() : null,
                perimetry.hasAnyValue() ? perimetry : null
        );
    }

    private static StudentWorkoutCompletionResponse toCompletionResponse(StudentWorkoutCompletion completion) {
        List<UUID> exerciseIds = new ArrayList<>();
        String raw = completion.getCompletedExerciseIds();
        if (raw != null && !raw.isBlank()) {
            Arrays.stream(raw.split(","))
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .forEach(s -> {
                        try {
                            exerciseIds.add(UUID.fromString(s));
                        } catch (IllegalArgumentException ignored) {
                            // Ignora entradas inválidas legadas
                        }
                    });
        }
        return new StudentWorkoutCompletionResponse(
                completion.getId(),
                completion.getWorkoutPlan().getId(),
                completion.getWorkoutPlan().getDivisionLabel(),
                completion.getWorkoutPlan().getTitle(),
                completion.getCompletedDate(),
                exerciseIds,
                completion.getCompletedExercisesCount(),
                completion.getTotalExercisesCount(),
                completion.getNotes(),
                completion.getCompletedAt()
        );
    }

    private static AuditActor studentActor(Student student, String ip, String userAgent) {
        String contact = student.getEmail() != null ? student.getEmail() : student.getPhone();
        return AuditActor.student(contact, student.getFullName(), ip, userAgent);
    }

    private static ZoneId resolveZoneId(String raw) {
        try {
            return (raw == null || raw.isBlank())
                    ? ZoneId.of("America/Sao_Paulo")
                    : ZoneId.of(raw.trim());
        } catch (RuntimeException ex) {
            return ZoneId.of("America/Sao_Paulo");
        }
    }
}
