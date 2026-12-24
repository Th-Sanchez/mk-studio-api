package com.mkstudio.student;

import com.mkstudio.common.ConflictException;
import com.mkstudio.common.NormalizationUtils;
import com.mkstudio.common.ResourceNotFoundException;
import com.mkstudio.notification.StudentRegisteredEvent;
import com.mkstudio.photo.EvolutionPhotoService;
import com.mkstudio.settings.StudioSettingsService;
import com.mkstudio.student.dto.AnamnesisHistoryItemResponse;
import com.mkstudio.student.dto.BodyPerimetryDto;
import com.mkstudio.student.dto.CreateReassessmentRequest;
import com.mkstudio.student.dto.PagedResponse;
import com.mkstudio.student.dto.PublicRegistrationRequest;
import com.mkstudio.student.dto.PublicRegistrationResponse;
import com.mkstudio.student.dto.ReassessmentDueStudentResponse;
import com.mkstudio.student.dto.StudentDataExportResponse;
import com.mkstudio.student.dto.StudentDataExportResult;
import com.mkstudio.student.dto.StudentDetailResponse;
import com.mkstudio.student.dto.StudentListItemResponse;
import com.mkstudio.student.dto.StudentPdfResult;
import com.mkstudio.student.dto.StudentSummaryCountsResponse;
import com.mkstudio.student.dto.TrainingNoteResponse;
import com.mkstudio.student.dto.UpdateAssessmentRequest;
import com.mkstudio.student.dto.UpdateStudentBillingPlanRequest;
import com.mkstudio.student.dto.UpdateStudentRequest;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StudentService {

    private static final int MAX_SIGNATURE_LENGTH = 500_000;

    private final StudentRepository studentRepository;
    private final StudentAnamnesisRepository anamnesisRepository;
    private final StudentPdfService studentPdfService;
    private final StudentTrainingNoteRepository trainingNoteRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final EvolutionPhotoService evolutionPhotoService;
    private final int defaultReassessmentDueDays;
    private final StudioSettingsService studioSettingsService;

    public StudentService(
            StudentRepository studentRepository,
            StudentAnamnesisRepository anamnesisRepository,
            StudentPdfService studentPdfService
    ) {
        this(
                studentRepository,
                anamnesisRepository,
                studentPdfService,
                (StudentTrainingNoteRepository) null,
                (ApplicationEventPublisher) null,
                (EvolutionPhotoService) null,
                60
        );
    }

    @Autowired
    public StudentService(
            StudentRepository studentRepository,
            StudentAnamnesisRepository anamnesisRepository,
            StudentPdfService studentPdfService,
            ObjectProvider<StudentTrainingNoteRepository> trainingNoteRepositoryProvider,
            ObjectProvider<ApplicationEventPublisher> eventPublisherProvider,
            ObjectProvider<EvolutionPhotoService> evolutionPhotoServiceProvider,
            ObjectProvider<StudioSettingsService> studioSettingsServiceProvider,
            @Value("${app.assessment.reassessment-due-days:60}") int defaultReassessmentDueDays
    ) {
        this(
                studentRepository,
                anamnesisRepository,
                studentPdfService,
                trainingNoteRepositoryProvider != null ? trainingNoteRepositoryProvider.getIfAvailable() : null,
                eventPublisherProvider != null ? eventPublisherProvider.getIfAvailable() : null,
                evolutionPhotoServiceProvider != null ? evolutionPhotoServiceProvider.getIfAvailable() : null,
                defaultReassessmentDueDays,
                studioSettingsServiceProvider != null ? studioSettingsServiceProvider.getIfAvailable() : null
        );
    }

    StudentService(
            StudentRepository studentRepository,
            StudentAnamnesisRepository anamnesisRepository,
            StudentPdfService studentPdfService,
            StudentTrainingNoteRepository trainingNoteRepository,
            ApplicationEventPublisher eventPublisher
    ) {
        this(
                studentRepository,
                anamnesisRepository,
                studentPdfService,
                trainingNoteRepository,
                eventPublisher,
                null,
                60
        );
    }

    StudentService(
            StudentRepository studentRepository,
            StudentAnamnesisRepository anamnesisRepository,
            StudentPdfService studentPdfService,
            StudentTrainingNoteRepository trainingNoteRepository,
            ApplicationEventPublisher eventPublisher,
            EvolutionPhotoService evolutionPhotoService
    ) {
        this(
                studentRepository,
                anamnesisRepository,
                studentPdfService,
                trainingNoteRepository,
                eventPublisher,
                evolutionPhotoService,
                60
        );
    }

    StudentService(
            StudentRepository studentRepository,
            StudentAnamnesisRepository anamnesisRepository,
            StudentPdfService studentPdfService,
            StudentTrainingNoteRepository trainingNoteRepository,
            ApplicationEventPublisher eventPublisher,
            EvolutionPhotoService evolutionPhotoService,
            int defaultReassessmentDueDays
    ) {
        this(
                studentRepository,
                anamnesisRepository,
                studentPdfService,
                trainingNoteRepository,
                eventPublisher,
                evolutionPhotoService,
                defaultReassessmentDueDays,
                null
        );
    }

    StudentService(
            StudentRepository studentRepository,
            StudentAnamnesisRepository anamnesisRepository,
            StudentPdfService studentPdfService,
            StudentTrainingNoteRepository trainingNoteRepository,
            ApplicationEventPublisher eventPublisher,
            EvolutionPhotoService evolutionPhotoService,
            int defaultReassessmentDueDays,
            StudioSettingsService studioSettingsService
    ) {
        this.studentRepository = studentRepository;
        this.anamnesisRepository = anamnesisRepository;
        this.studentPdfService = studentPdfService;
        this.trainingNoteRepository = trainingNoteRepository;
        this.eventPublisher = eventPublisher;
        this.evolutionPhotoService = evolutionPhotoService;
        this.defaultReassessmentDueDays = Math.min(365, Math.max(1, defaultReassessmentDueDays));
        this.studioSettingsService = studioSettingsService;
    }

    @Transactional
    public PublicRegistrationResponse register(
            PublicRegistrationRequest request,
            String clientIp,
            String userAgent
    ) {
        PublicRegistrationRequest.PersonalData personal = request.personalData();
        PublicRegistrationRequest.AddressData address = personal.address();
        PublicRegistrationRequest.EmergencyContact emergency = request.emergencyContact();
        PublicRegistrationRequest.GoalsAndExpectations goals = request.goalsAndExpectations();
        PublicRegistrationRequest.PhysicalAssessment assessment = request.physicalAssessment();
        PublicRegistrationRequest.ConsentData consent = request.consent();

        String normalizedPhone = validateAndNormalizePhone(personal.phone(), "WhatsApp do aluno");
        String normalizedEmergencyPhone = validateAndNormalizePhone(emergency.phone(), "Telefone de emergência");
        String normalizedZipCode = validateAndNormalizeZipCode(address.zipCode());
        String normalizedState = validateAndNormalizeState(address.state());

        if (goals.primaryGoal() == PrimaryGoal.OTHER
                && NormalizationUtils.trimToNull(goals.primaryGoalOther()) == null) {
            throw new IllegalArgumentException("Descreva seu objetivo principal ao selecionar 'Outros'.");
        }

        validateSignatureImage(consent.signatureImage());

        if (studentRepository.existsByPhone(normalizedPhone)) {
            throw new ConflictException(
                    "Já existe um cadastro com este WhatsApp. Caso precise atualizar seus dados, avise o personal."
            );
        }

        Student student = new Student();
        student.setFullName(personal.fullName().trim());
        student.setBirthDate(personal.birthDate());
        student.setGender(personal.gender());
        student.setPhone(normalizedPhone);
        student.setEmail(NormalizationUtils.normalizeEmail(personal.email()));
        student.setAddressZipCode(normalizedZipCode);
        student.setAddressStreet(address.street().trim());
        student.setAddressNumber(address.number().trim());
        student.setAddressComplement(NormalizationUtils.trimToNull(address.complement()));
        student.setAddressNeighborhood(address.neighborhood().trim());
        student.setAddressCity(address.city().trim());
        student.setAddressState(normalizedState);
        student.setEmergencyContactName(emergency.fullName().trim());
        student.setEmergencyContactRelationship(emergency.relationship().trim());
        student.setEmergencyContactPhone(normalizedEmergencyPhone);
        student.setStatus(StudentStatus.NEW);

        Student savedStudent = studentRepository.save(student);

        List<String> alerts = HealthAlertExtractor.extractAlerts(request.medicalHistory());
        Instant signedAt = Instant.now();

        StudentAnamnesis anamnesis = new StudentAnamnesis();
        anamnesis.setStudent(savedStudent);
        anamnesis.setMedicalHistory(request.medicalHistory());
        anamnesis.setPhysicalActivityHistory(request.physicalActivityHistory());
        anamnesis.setPrimaryGoal(goals.primaryGoal());
        anamnesis.setPrimaryGoalOther(NormalizationUtils.trimToNull(goals.primaryGoalOther()));
        anamnesis.setSecondaryGoal(NormalizationUtils.trimToNull(goals.secondaryGoal()));
        anamnesis.setFocusBodyArea(NormalizationUtils.trimToNull(goals.focusBodyArea()));
        anamnesis.setWeeklyAvailability(goals.weeklyAvailability().trim());
        anamnesis.setIntendedWeeklyFrequency(goals.intendedWeeklyFrequency().shortValue());

        if (assessment != null) {
            anamnesis.setWeightKg(assessment.weightKg());
            anamnesis.setHeightCm(assessment.heightCm());
            anamnesis.setBodyFatPercentage(assessment.bodyFatPercentage());
            anamnesis.setMuscleMassKg(assessment.muscleMassKg());
            anamnesis.setBloodPressure(NormalizationUtils.trimToNull(assessment.bloodPressure()));
            anamnesis.setRestingHeartRate(
                    assessment.restingHeartRate() == null ? null : assessment.restingHeartRate().shortValue()
            );
        }

        anamnesis.setHasHealthAlerts(!alerts.isEmpty());
        anamnesis.setHealthAlertsCount((short) alerts.size());
        anamnesis.setTermsVersion(consent.termsVersion().trim());
        anamnesis.setTermsAccepted(consent.termsAccepted());
        anamnesis.setLgpdConsentAccepted(consent.lgpdConsentAccepted());
        anamnesis.setSignerName(consent.signerName().trim());
        anamnesis.setSignatureImage(consent.signatureImage().trim());
        anamnesis.setSignedAt(signedAt);
        anamnesis.setSignerIp(truncate(NormalizationUtils.trimToNull(clientIp), 64));
        anamnesis.setSignerUserAgent(truncate(NormalizationUtils.trimToNull(userAgent), 300));

        StudentAnamnesis savedAnamnesis = anamnesisRepository.save(anamnesis);

        if (eventPublisher != null) {
            eventPublisher.publishEvent(new StudentRegisteredEvent(
                    savedStudent.getId(),
                    savedStudent.getFullName(),
                    savedStudent.getPhone(),
                    alerts.size()
            ));
        }

        return new PublicRegistrationResponse(
                savedStudent.getId(),
                savedAnamnesis.getId(),
                savedStudent.getFullName(),
                savedStudent.getStatus(),
                savedAnamnesis.getSignedAt()
        );
    }

    @Transactional(readOnly = true)
    public StudentSummaryCountsResponse getSummary() {
        long total = studentRepository.count();
        long newCount = studentRepository.countByStatus(StudentStatus.NEW);
        long activeCount = studentRepository.countByStatus(StudentStatus.ACTIVE);
        long inactiveCount = studentRepository.countByStatus(StudentStatus.INACTIVE);
        long withHealthAlertsCount = studentRepository.countWithHealthAlerts();

        return new StudentSummaryCountsResponse(
                total,
                newCount,
                activeCount,
                inactiveCount,
                withHealthAlertsCount
        );
    }

    @Transactional(readOnly = true)
    public List<ReassessmentDueStudentResponse> listReassessmentsDue(Integer daysOverride) {
        int thresholdDays = daysOverride != null
                ? Math.min(365, Math.max(1, daysOverride))
                : (studioSettingsService != null
                        ? studioSettingsService.getReassessmentDueDays()
                        : defaultReassessmentDueDays);
        Instant now = Instant.now();
        Instant cutoff = now.minus(Duration.ofDays(thresholdDays));

        List<Student> activeStudents = studentRepository.findAllByStatusOrderByFullNameAsc(StudentStatus.ACTIVE);
        if (activeStudents.isEmpty()) {
            return List.of();
        }

        List<UUID> studentIds = activeStudents.stream().map(Student::getId).toList();
        Map<UUID, StudentAnamnesis> latestByStudent = anamnesisRepository.findLatestByStudentIds(studentIds)
                .stream()
                .collect(Collectors.toMap(
                        a -> a.getStudent().getId(),
                        Function.identity(),
                        (first, second) -> first
                ));

        return activeStudents.stream()
                .map(student -> {
                    StudentAnamnesis latest = latestByStudent.get(student.getId());
                    Instant lastAt = latest != null && latest.getCreatedAt() != null
                            ? latest.getCreatedAt()
                            : student.getCreatedAt();
                    if (lastAt == null || lastAt.isAfter(cutoff)) {
                        return null;
                    }
                    long daysSince = Math.max(0, Duration.between(lastAt, now).toDays());
                    return new ReassessmentDueStudentResponse(
                            student.getId(),
                            student.getFullName(),
                            student.getPhone(),
                            lastAt,
                            daysSince,
                            thresholdDays,
                            daysSince >= 90
                    );
                })
                .filter(item -> item != null)
                .sorted(Comparator
                        .comparingLong(ReassessmentDueStudentResponse::daysSinceLastAssessment)
                        .reversed()
                        .thenComparing(ReassessmentDueStudentResponse::fullName, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    @Transactional(readOnly = true)
    public PagedResponse<StudentListItemResponse> list(
            String search,
            StudentStatus status,
            boolean onlyHealthAlerts,
            int page,
            int size
    ) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(100, Math.max(1, size));
        String searchPattern = buildSearchPattern(search);

        PageRequest pageable = PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<Student> studentPage = studentRepository.searchStudents(status, searchPattern, onlyHealthAlerts, pageable);

        List<UUID> studentIds = studentPage.getContent().stream().map(Student::getId).toList();
        Map<UUID, StudentAnamnesis> latestByStudent = studentIds.isEmpty()
                ? Map.of()
                : anamnesisRepository.findLatestByStudentIds(studentIds).stream()
                        .collect(Collectors.toMap(
                                a -> a.getStudent().getId(),
                                Function.identity(),
                                (first, second) -> first
                        ));

        Page<StudentListItemResponse> mapped = studentPage.map(student -> {
            StudentAnamnesis anamnesis = latestByStudent.get(student.getId());
            List<String> alerts = anamnesis == null
                    ? List.of()
                    : HealthAlertExtractor.extractAlerts(anamnesis.getMedicalHistory());
            return new StudentListItemResponse(
                    student.getId(),
                    student.getFullName(),
                    student.calculateAge(),
                    student.getPhone(),
                    anamnesis == null ? null : anamnesis.getPrimaryGoal(),
                    anamnesis == null ? null : anamnesis.getPrimaryGoalOther(),
                    anamnesis == null ? null : anamnesis.getWeeklyAvailability(),
                    anamnesis == null || anamnesis.getIntendedWeeklyFrequency() == null
                            ? null
                            : anamnesis.getIntendedWeeklyFrequency().intValue(),
                    anamnesis != null && anamnesis.isHasHealthAlerts(),
                    anamnesis == null || anamnesis.getHealthAlertsCount() == null
                            ? alerts.size()
                            : anamnesis.getHealthAlertsCount().intValue(),
                    alerts,
                    student.getStatus(),
                    student.getCreatedAt(),
                    student.getPlanName(),
                    student.getMonthlyFeeCents(),
                    student.getBillingDueDay() == null ? null : student.getBillingDueDay().intValue()
            );
        });

        return PagedResponse.from(mapped);
    }

    @Transactional(readOnly = true)
    public StudentDetailResponse getDetail(UUID studentId) {
        Student student = findStudentOrThrow(studentId);
        StudentAnamnesis anamnesis = anamnesisRepository
                .findFirstByStudentIdOrderByCreatedAtDesc(studentId)
                .orElse(null);

        return toDetailResponse(student, anamnesis);
    }

    @Transactional(readOnly = true)
    public List<AnamnesisHistoryItemResponse> listAnamnesisHistory(UUID studentId) {
        findStudentOrThrow(studentId);
        return anamnesisRepository.findAllByStudentIdOrderByCreatedAtDesc(studentId).stream()
                .map(this::toHistoryItemResponse)
                .toList();
    }

    @Transactional
    public StudentDetailResponse createReassessment(UUID studentId, CreateReassessmentRequest request) {
        Student student = findStudentOrThrow(studentId);
        StudentAnamnesis latest = anamnesisRepository
                .findFirstByStudentIdOrderByCreatedAtDesc(studentId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Este aluno ainda não possui anamnese inicial para reavaliação."
                ));

        String bloodPressure = NormalizationUtils.trimToNull(request.bloodPressure());
        String professionalNotes = NormalizationUtils.trimToNull(request.professionalNotes());

        boolean hasAnyMetric = request.weightKg() != null
                || request.heightCm() != null
                || request.bodyFatPercentage() != null
                || request.muscleMassKg() != null
                || bloodPressure != null
                || request.restingHeartRate() != null
                || professionalNotes != null
                || (request.perimetry() != null && request.perimetry().hasAnyValue());
        if (!hasAnyMetric) {
            throw new IllegalArgumentException(
                    "Informe ao menos uma métrica física ou observação para registrar a reavaliação."
            );
        }

        PrimaryGoal effectiveGoal = request.primaryGoal() != null
                ? request.primaryGoal()
                : latest.getPrimaryGoal();
        String effectiveGoalOther = null;
        if (effectiveGoal == PrimaryGoal.OTHER) {
            effectiveGoalOther = request.primaryGoalOther() != null
                    ? NormalizationUtils.trimToNull(request.primaryGoalOther())
                    : latest.getPrimaryGoalOther();
            if (effectiveGoalOther == null) {
                throw new IllegalArgumentException("Descreva o objetivo principal ao selecionar 'Outros'.");
            }
        }

        String effectiveSecondaryGoal = request.secondaryGoal() != null
                ? NormalizationUtils.trimToNull(request.secondaryGoal())
                : latest.getSecondaryGoal();
        String effectiveFocusBodyArea = request.focusBodyArea() != null
                ? NormalizationUtils.trimToNull(request.focusBodyArea())
                : latest.getFocusBodyArea();
        String trimmedAvailability = NormalizationUtils.trimToNull(request.weeklyAvailability());
        String effectiveAvailability = trimmedAvailability != null
                ? trimmedAvailability
                : latest.getWeeklyAvailability();
        short effectiveFrequency = request.intendedWeeklyFrequency() != null
                ? request.intendedWeeklyFrequency().shortValue()
                : latest.getIntendedWeeklyFrequency();

        StudentAnamnesis reassessment = new StudentAnamnesis();
        reassessment.setStudent(student);
        reassessment.setMedicalHistory(latest.getMedicalHistory());
        reassessment.setPhysicalActivityHistory(latest.getPhysicalActivityHistory());
        reassessment.setPrimaryGoal(effectiveGoal);
        reassessment.setPrimaryGoalOther(effectiveGoalOther);
        reassessment.setSecondaryGoal(effectiveSecondaryGoal);
        reassessment.setFocusBodyArea(effectiveFocusBodyArea);
        reassessment.setWeeklyAvailability(effectiveAvailability);
        reassessment.setIntendedWeeklyFrequency(effectiveFrequency);

        reassessment.setWeightKg(request.weightKg());
        reassessment.setHeightCm(request.heightCm());
        reassessment.setBodyFatPercentage(request.bodyFatPercentage());
        reassessment.setMuscleMassKg(request.muscleMassKg());
        reassessment.setBloodPressure(bloodPressure);
        reassessment.setRestingHeartRate(
                request.restingHeartRate() == null ? null : request.restingHeartRate().shortValue()
        );
        reassessment.setProfessionalNotes(professionalNotes);
        applyPerimetry(reassessment, request.perimetry());

        reassessment.setHasHealthAlerts(latest.isHasHealthAlerts());
        reassessment.setHealthAlertsCount(latest.getHealthAlertsCount());
        reassessment.setTermsVersion(latest.getTermsVersion());
        reassessment.setTermsAccepted(latest.isTermsAccepted());
        reassessment.setLgpdConsentAccepted(latest.isLgpdConsentAccepted());
        reassessment.setSignerName(latest.getSignerName());
        reassessment.setSignatureImage(latest.getSignatureImage());
        reassessment.setSignedAt(latest.getSignedAt());
        reassessment.setSignerIp(latest.getSignerIp());
        reassessment.setSignerUserAgent(latest.getSignerUserAgent());

        Instant now = Instant.now();
        Instant nextCreatedAt = (latest.getCreatedAt() != null && !now.isAfter(latest.getCreatedAt()))
                ? latest.getCreatedAt().plusMillis(1)
                : now;
        reassessment.setCreatedAt(nextCreatedAt);

        StudentAnamnesis saved = anamnesisRepository.save(reassessment);
        return toDetailResponse(student, saved);
    }

    @Transactional(readOnly = true)
    public StudentPdfResult exportPdf(UUID studentId) {
        Student student = findStudentOrThrow(studentId);
        StudentAnamnesis anamnesis = anamnesisRepository
                .findFirstByStudentIdOrderByCreatedAtDesc(studentId)
                .orElse(null);
        byte[] content = studentPdfService.generateAnamnesisPdf(student, anamnesis);
        return new StudentPdfResult(content, studentPdfService.buildFilename(student));
    }

    @Transactional(readOnly = true)
    public StudentDataExportResult exportStudentData(UUID studentId) {
        Student student = findStudentOrThrow(studentId);
        List<StudentAnamnesis> anamneses = anamnesisRepository.findAllByStudentIdOrderByCreatedAtDesc(studentId);

        List<StudentDataExportResponse.AnamnesisExport> exportedAnamneses = anamneses.stream()
                .map(this::toAnamnesisExport)
                .toList();
        List<TrainingNoteResponse> exportedTrainingNotes = trainingNoteRepository == null
                ? List.of()
                : trainingNoteRepository.findAllByStudentIdOrderBySessionDateDescCreatedAtDesc(studentId)
                        .stream()
                        .map(TrainingNoteResponse::from)
                        .toList();

        StudentDataExportResponse payload = new StudentDataExportResponse(
                "1.0",
                "LGPD (Lei 13.709/2018) - Art. 18, incisos II e V (Acesso e Portabilidade)",
                Instant.now(),
                new StudentDataExportResponse.DataControllerInfo("MK Studio", "Piracaia - SP"),
                new StudentDataExportResponse.StudentPersonalExport(
                        student.getId(),
                        student.getFullName(),
                        student.getBirthDate(),
                        student.calculateAge(),
                        student.getGender(),
                        student.getPhone(),
                        student.getEmail(),
                        toAddressResponse(student),
                        toEmergencyContactResponse(student),
                        student.getStatus(),
                        student.getCreatedAt(),
                        student.getUpdatedAt()
                ),
                exportedAnamneses,
                exportedTrainingNotes
        );

        return new StudentDataExportResult(
                payload,
                StudentPdfService.buildExportFilename(student, "dados-titular", "json")
        );
    }

    @Transactional
    public StudentDetailResponse updateStudent(UUID studentId, UpdateStudentRequest request) {
        Student student = findStudentOrThrow(studentId);

        String normalizedPhone = validateAndNormalizePhone(request.phone(), "WhatsApp do aluno");
        String normalizedEmergencyPhone = validateAndNormalizePhone(
                request.emergencyContact().phone(),
                "Telefone de emergência"
        );
        String normalizedZipCode = validateAndNormalizeZipCode(request.address().zipCode());
        String normalizedState = validateAndNormalizeState(request.address().state());

        if (studentRepository.existsByPhoneAndIdNot(normalizedPhone, studentId)) {
            throw new ConflictException("Já existe outro aluno cadastrado com este número de WhatsApp.");
        }

        student.setFullName(request.fullName().trim());
        student.setBirthDate(request.birthDate());
        student.setGender(request.gender());
        student.setPhone(normalizedPhone);
        student.setEmail(NormalizationUtils.normalizeEmail(request.email()));
        student.setAddressZipCode(normalizedZipCode);
        student.setAddressStreet(request.address().street().trim());
        student.setAddressNumber(request.address().number().trim());
        student.setAddressComplement(NormalizationUtils.trimToNull(request.address().complement()));
        student.setAddressNeighborhood(request.address().neighborhood().trim());
        student.setAddressCity(request.address().city().trim());
        student.setAddressState(normalizedState);
        student.setEmergencyContactName(request.emergencyContact().fullName().trim());
        student.setEmergencyContactRelationship(request.emergencyContact().relationship().trim());
        student.setEmergencyContactPhone(normalizedEmergencyPhone);
        applyStatus(student, request.status());

        studentRepository.save(student);
        return getDetail(studentId);
    }

    @Transactional
    public StudentDetailResponse updateAssessment(
            UUID studentId,
            UUID anamnesisId,
            UpdateAssessmentRequest request
    ) {
        Student student = findStudentOrThrow(studentId);
        StudentAnamnesis anamnesis = anamnesisRepository.findByIdAndStudentId(anamnesisId, studentId)
                .orElseThrow(() -> new ResourceNotFoundException("Anamnese não encontrada para este aluno."));

        anamnesis.setWeightKg(request.weightKg());
        anamnesis.setHeightCm(request.heightCm());
        anamnesis.setBodyFatPercentage(request.bodyFatPercentage());
        anamnesis.setMuscleMassKg(request.muscleMassKg());
        anamnesis.setBloodPressure(NormalizationUtils.trimToNull(request.bloodPressure()));
        anamnesis.setRestingHeartRate(
                request.restingHeartRate() == null ? null : request.restingHeartRate().shortValue()
        );
        anamnesis.setProfessionalNotes(NormalizationUtils.trimToNull(request.professionalNotes()));
        applyPerimetry(anamnesis, request.perimetry());

        StudentAnamnesis saved = anamnesisRepository.save(anamnesis);
        return toDetailResponse(student, saved);
    }

    @Transactional
    public StudentDetailResponse updateStatus(UUID studentId, StudentStatus status) {
        Student student = findStudentOrThrow(studentId);
        applyStatus(student, status);
        studentRepository.save(student);
        return getDetail(studentId);
    }

    @Transactional
    public StudentDetailResponse updateBillingPlan(UUID studentId, UpdateStudentBillingPlanRequest request) {
        Student student = findStudentOrThrow(studentId);
        String trimmedPlanName = NormalizationUtils.trimToNull(request.planName());
        Integer feeCents = request.monthlyFeeCents();
        Integer dueDay = request.billingDueDay();

        if (trimmedPlanName == null && feeCents == null && dueDay == null) {
            student.setPlanName(null);
            student.setMonthlyFeeCents(null);
            student.setBillingDueDay(null);
        } else {
            if (feeCents == null || dueDay == null) {
                throw new IllegalArgumentException(
                        "Informe o valor mensal e o dia de vencimento (1 a 28) para configurar o plano."
                );
            }
            student.setPlanName(trimmedPlanName != null ? trimmedPlanName : "Plano Mensal");
            student.setMonthlyFeeCents(feeCents);
            student.setBillingDueDay(dueDay.shortValue());
        }

        Student saved = studentRepository.save(student);
        StudentAnamnesis anamnesis = anamnesisRepository
                .findFirstByStudentIdOrderByCreatedAtDesc(studentId)
                .orElse(null);
        return toDetailResponse(saved, anamnesis);
    }

    private static void applyStatus(Student student, StudentStatus nextStatus) {
        if (nextStatus == StudentStatus.INACTIVE) {
            if (student.getInactivatedAt() == null) {
                student.setInactivatedAt(Instant.now());
            }
        } else {
            student.setInactivatedAt(null);
        }
        student.setStatus(nextStatus);
    }

    @Transactional
    public void deleteStudent(UUID studentId) {
        if (!studentRepository.existsById(studentId)) {
            throw new ResourceNotFoundException("Aluno não encontrado.");
        }
        if (evolutionPhotoService != null) {
            evolutionPhotoService.deleteAllForStudent(studentId);
        }
        studentRepository.deleteById(studentId);
    }

    private Student findStudentOrThrow(UUID studentId) {
        return studentRepository.findById(studentId)
                .orElseThrow(() -> new ResourceNotFoundException("Aluno não encontrado."));
    }

    private StudentDetailResponse toDetailResponse(Student student, StudentAnamnesis anamnesis) {
        StudentDetailResponse.AnamnesisDetailResponse anamnesisDto = null;
        if (anamnesis != null) {
            List<String> alerts = HealthAlertExtractor.extractAlerts(anamnesis.getMedicalHistory());
            anamnesisDto = new StudentDetailResponse.AnamnesisDetailResponse(
                    anamnesis.getId(),
                    anamnesis.getMedicalHistory(),
                    anamnesis.getPhysicalActivityHistory(),
                    anamnesis.getPrimaryGoal(),
                    anamnesis.getPrimaryGoalOther(),
                    anamnesis.getSecondaryGoal(),
                    anamnesis.getFocusBodyArea(),
                    anamnesis.getWeeklyAvailability(),
                    anamnesis.getIntendedWeeklyFrequency() == null ? 0 : anamnesis.getIntendedWeeklyFrequency().intValue(),
                    toAssessmentResponse(anamnesis),
                    anamnesis.isHasHealthAlerts(),
                    anamnesis.getHealthAlertsCount() == null ? alerts.size() : anamnesis.getHealthAlertsCount().intValue(),
                    alerts,
                    new StudentDetailResponse.ConsentResponse(
                            anamnesis.getTermsVersion(),
                            anamnesis.isTermsAccepted(),
                            anamnesis.isLgpdConsentAccepted(),
                            anamnesis.getSignerName(),
                            anamnesis.getSignatureImage(),
                            anamnesis.getSignedAt()
                    ),
                    anamnesis.getCreatedAt(),
                    anamnesis.getUpdatedAt()
            );
        }

        return new StudentDetailResponse(
                student.getId(),
                student.getFullName(),
                student.getBirthDate(),
                student.calculateAge(),
                student.getGender(),
                student.getPhone(),
                student.getEmail(),
                toAddressResponse(student),
                toEmergencyContactResponse(student),
                student.getStatus(),
                student.getCreatedAt(),
                student.getUpdatedAt(),
                anamnesisDto,
                student.getPlanName(),
                student.getMonthlyFeeCents(),
                student.getBillingDueDay() == null ? null : student.getBillingDueDay().intValue(),
                student.isCommunicationsOptIn()
        );
    }

    @Transactional
    public StudentDetailResponse updateCommunicationsOptIn(UUID studentId, boolean optIn) {
        Student student = findStudentOrThrow(studentId);
        student.setCommunicationsOptIn(optIn);
        student.setCommunicationsOptInUpdatedAt(Instant.now());
        Student saved = studentRepository.save(student);
        StudentAnamnesis latest = anamnesisRepository
                .findFirstByStudentIdOrderByCreatedAtDesc(studentId)
                .orElse(null);
        return toDetailResponse(saved, latest);
    }

    private AnamnesisHistoryItemResponse toHistoryItemResponse(StudentAnamnesis anamnesis) {
        List<String> alerts = HealthAlertExtractor.extractAlerts(anamnesis.getMedicalHistory());
        return new AnamnesisHistoryItemResponse(
                anamnesis.getId(),
                anamnesis.getPrimaryGoal(),
                anamnesis.getPrimaryGoalOther(),
                anamnesis.getSecondaryGoal(),
                anamnesis.getFocusBodyArea(),
                anamnesis.getWeeklyAvailability(),
                anamnesis.getIntendedWeeklyFrequency() == null ? 0 : anamnesis.getIntendedWeeklyFrequency().intValue(),
                toAssessmentResponse(anamnesis),
                anamnesis.isHasHealthAlerts(),
                anamnesis.getHealthAlertsCount() == null ? alerts.size() : anamnesis.getHealthAlertsCount().intValue(),
                alerts,
                anamnesis.getTermsVersion(),
                anamnesis.getSignedAt(),
                anamnesis.getCreatedAt(),
                anamnesis.getUpdatedAt()
        );
    }

    private StudentDataExportResponse.AnamnesisExport toAnamnesisExport(StudentAnamnesis anamnesis) {
        List<String> alerts = HealthAlertExtractor.extractAlerts(anamnesis.getMedicalHistory());
        return new StudentDataExportResponse.AnamnesisExport(
                anamnesis.getId(),
                anamnesis.getMedicalHistory(),
                anamnesis.getPhysicalActivityHistory(),
                anamnesis.getPrimaryGoal(),
                anamnesis.getPrimaryGoalOther(),
                anamnesis.getSecondaryGoal(),
                anamnesis.getFocusBodyArea(),
                anamnesis.getWeeklyAvailability(),
                anamnesis.getIntendedWeeklyFrequency() == null ? 0 : anamnesis.getIntendedWeeklyFrequency().intValue(),
                toAssessmentResponse(anamnesis),
                anamnesis.isHasHealthAlerts(),
                anamnesis.getHealthAlertsCount() == null ? alerts.size() : anamnesis.getHealthAlertsCount().intValue(),
                alerts,
                new StudentDataExportResponse.ConsentExport(
                        anamnesis.getTermsVersion(),
                        anamnesis.isTermsAccepted(),
                        anamnesis.isLgpdConsentAccepted(),
                        anamnesis.getSignerName(),
                        anamnesis.getSignatureImage(),
                        anamnesis.getSignedAt(),
                        anamnesis.getSignerIp(),
                        anamnesis.getSignerUserAgent()
                ),
                anamnesis.getCreatedAt(),
                anamnesis.getUpdatedAt()
        );
    }

    private StudentDetailResponse.AddressResponse toAddressResponse(Student student) {
        return new StudentDetailResponse.AddressResponse(
                student.getAddressZipCode(),
                student.getAddressStreet(),
                student.getAddressNumber(),
                student.getAddressComplement(),
                student.getAddressNeighborhood(),
                student.getAddressCity(),
                student.getAddressState()
        );
    }

    private StudentDetailResponse.EmergencyContactResponse toEmergencyContactResponse(Student student) {
        return new StudentDetailResponse.EmergencyContactResponse(
                student.getEmergencyContactName(),
                student.getEmergencyContactRelationship(),
                student.getEmergencyContactPhone()
        );
    }

    private StudentDetailResponse.AssessmentResponse toAssessmentResponse(StudentAnamnesis anamnesis) {
        BodyPerimetryDto perimetry = new BodyPerimetryDto(
                anamnesis.getChestCm(),
                anamnesis.getWaistCm(),
                anamnesis.getAbdomenCm(),
                anamnesis.getHipCm(),
                anamnesis.getRightArmCm(),
                anamnesis.getLeftArmCm(),
                anamnesis.getRightThighCm(),
                anamnesis.getLeftThighCm(),
                anamnesis.getCalfCm()
        );
        return new StudentDetailResponse.AssessmentResponse(
                anamnesis.getWeightKg(),
                anamnesis.getHeightCm(),
                anamnesis.getBodyFatPercentage(),
                anamnesis.getMuscleMassKg(),
                anamnesis.getBloodPressure(),
                anamnesis.getRestingHeartRate() == null ? null : anamnesis.getRestingHeartRate().intValue(),
                anamnesis.getProfessionalNotes(),
                perimetry.hasAnyValue() ? perimetry : null
        );
    }

    private static void applyPerimetry(StudentAnamnesis anamnesis, BodyPerimetryDto perimetry) {
        if (perimetry == null) {
            return;
        }
        anamnesis.setChestCm(perimetry.chestCm());
        anamnesis.setWaistCm(perimetry.waistCm());
        anamnesis.setAbdomenCm(perimetry.abdomenCm());
        anamnesis.setHipCm(perimetry.hipCm());
        anamnesis.setRightArmCm(perimetry.rightArmCm());
        anamnesis.setLeftArmCm(perimetry.leftArmCm());
        anamnesis.setRightThighCm(perimetry.rightThighCm());
        anamnesis.setLeftThighCm(perimetry.leftThighCm());
        anamnesis.setCalfCm(perimetry.calfCm());
    }

    private String validateAndNormalizePhone(String rawPhone, String fieldLabel) {
        String digits = NormalizationUtils.digitsOnly(rawPhone);
        if (digits == null || (digits.length() != 10 && digits.length() != 11)) {
            throw new IllegalArgumentException(fieldLabel + " deve conter DDD + número (10 ou 11 dígitos).");
        }
        return digits;
    }

    private String validateAndNormalizeZipCode(String rawZipCode) {
        String digits = NormalizationUtils.digitsOnly(rawZipCode);
        if (digits == null || digits.length() != 8) {
            throw new IllegalArgumentException("CEP inválido. Informe 8 dígitos.");
        }
        return digits;
    }

    private String validateAndNormalizeState(String rawState) {
        String state = NormalizationUtils.normalizeState(rawState);
        if (state == null || !state.matches("^[A-Z]{2}$")) {
            throw new IllegalArgumentException("Estado (UF) inválido. Informe 2 letras (ex.: SP).");
        }
        return state;
    }

    private void validateSignatureImage(String signatureImage) {
        String trimmed = NormalizationUtils.trimToNull(signatureImage);
        if (trimmed == null || !trimmed.startsWith("data:image/")) {
            throw new IllegalArgumentException("Assinatura digital inválida. Assine no campo indicado.");
        }
        if (trimmed.length() > MAX_SIGNATURE_LENGTH) {
            throw new IllegalArgumentException("A imagem da assinatura excede o tamanho máximo permitido.");
        }
    }

    private String buildSearchPattern(String search) {
        String trimmed = NormalizationUtils.trimToNull(search);
        if (trimmed == null) {
            return "%";
        }
        String digits = NormalizationUtils.digitsOnly(trimmed);
        if (digits != null && digits.length() >= 4 && trimmed.matches("^[0-9()\\s+-]+$")) {
            return "%" + digits + "%";
        }
        return "%" + trimmed.toLowerCase(Locale.ROOT) + "%";
    }

    private String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
    }
}
