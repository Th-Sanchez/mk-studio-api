package com.mkstudio.student;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mkstudio.common.ConflictException;
import com.mkstudio.common.ResourceNotFoundException;
import com.mkstudio.notification.StudentRegisteredEvent;
import com.mkstudio.student.dto.AnamnesisHistoryItemResponse;
import com.mkstudio.student.dto.CreateReassessmentRequest;
import com.mkstudio.student.dto.PagedResponse;
import com.mkstudio.student.dto.PublicRegistrationRequest;
import com.mkstudio.student.dto.PublicRegistrationResponse;
import com.mkstudio.student.dto.StudentDataExportResult;
import com.mkstudio.student.dto.StudentDetailResponse;
import com.mkstudio.student.dto.StudentListItemResponse;
import com.mkstudio.student.dto.StudentPdfResult;
import com.mkstudio.student.dto.StudentSummaryCountsResponse;
import com.mkstudio.student.dto.UpdateAssessmentRequest;
import com.mkstudio.student.dto.UpdateStudentBillingPlanRequest;
import com.mkstudio.student.dto.UpdateStudentRequest;
import com.mkstudio.student.model.MedicalHistory;
import com.mkstudio.student.model.PhysicalActivityHistory;
import com.mkstudio.student.model.YesNoDetail;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

@ExtendWith(MockitoExtension.class)
class StudentServiceTest {

    @Mock
    private StudentRepository studentRepository;

    @Mock
    private StudentAnamnesisRepository anamnesisRepository;

    private StudentService studentService;

    @BeforeEach
    void setUp() {
        studentService = new StudentService(studentRepository, anamnesisRepository, new StudentPdfService());
    }

    @Test
    void registerNormalizesPersistsAndExtractsAlerts() {
        stubSaveGeneratingIds();
        when(studentRepository.existsByPhone("11987654321")).thenReturn(false);

        String longIp = "1".repeat(80);
        String longUserAgent = "Mozilla/5.0 ".repeat(35);

        PublicRegistrationRequest request = buildRegistrationRequest(
                "(11) 98765-4321",
                "(11) 3333-4444",
                "12970-000",
                " sp ",
                PrimaryGoal.MUSCLE_HYPERTROPHY,
                null,
                medicalHistoryWithAlerts(),
                "data:image/png;base64,abc123"
        );

        PublicRegistrationResponse response = studentService.register(request, longIp, longUserAgent);

        ArgumentCaptor<Student> studentCaptor = ArgumentCaptor.forClass(Student.class);
        verify(studentRepository).save(studentCaptor.capture());
        Student savedStudent = studentCaptor.getValue();
        assertThat(savedStudent.getFullName()).isEqualTo("Maria Silva");
        assertThat(savedStudent.getPhone()).isEqualTo("11987654321");
        assertThat(savedStudent.getEmergencyContactPhone()).isEqualTo("1133334444");
        assertThat(savedStudent.getAddressZipCode()).isEqualTo("12970000");
        assertThat(savedStudent.getAddressState()).isEqualTo("SP");
        assertThat(savedStudent.getEmail()).isEqualTo("maria@exemplo.com");
        assertThat(savedStudent.getAddressComplement()).isNull();
        assertThat(savedStudent.getStatus()).isEqualTo(StudentStatus.NEW);

        ArgumentCaptor<StudentAnamnesis> anamnesisCaptor = ArgumentCaptor.forClass(StudentAnamnesis.class);
        verify(anamnesisRepository).save(anamnesisCaptor.capture());
        StudentAnamnesis savedAnamnesis = anamnesisCaptor.getValue();
        assertThat(savedAnamnesis.isHasHealthAlerts()).isTrue();
        assertThat(savedAnamnesis.getHealthAlertsCount()).isGreaterThan((short) 0);
        assertThat(savedAnamnesis.getWeightKg()).isEqualByComparingTo("64.5");
        assertThat(savedAnamnesis.getHeightCm()).isEqualByComparingTo("168.0");
        assertThat(savedAnamnesis.getBodyFatPercentage()).isEqualByComparingTo("22.5");
        assertThat(savedAnamnesis.getMuscleMassKg()).isEqualByComparingTo("28.0");
        assertThat(savedAnamnesis.getBloodPressure()).isEqualTo("120/80");
        assertThat(savedAnamnesis.getRestingHeartRate()).isEqualTo((short) 68);
        assertThat(savedAnamnesis.getSignerIp()).hasSize(64);
        assertThat(savedAnamnesis.getSignerUserAgent()).hasSize(300);

        assertThat(response.studentId()).isNotNull();
        assertThat(response.anamnesisId()).isNotNull();
        assertThat(response.fullName()).isEqualTo("Maria Silva");
        assertThat(response.status()).isEqualTo(StudentStatus.NEW);
        assertThat(response.signedAt()).isNotNull();
    }

    @Test
    void registerThrowsConflictWhenPhoneAlreadyExists() {
        when(studentRepository.existsByPhone("11987654321")).thenReturn(true);

        PublicRegistrationRequest request = buildRegistrationRequest(
                "(11) 98765-4321",
                "(11) 3333-4444",
                "12970-000",
                "SP",
                PrimaryGoal.WEIGHT_LOSS,
                null,
                cleanMedicalHistory(),
                "data:image/png;base64,abc123"
        );

        assertThatThrownBy(() -> studentService.register(request, "127.0.0.1", "Agent"))
                .isInstanceOf(ConflictException.class);

        verify(studentRepository, never()).save(any());
        verify(anamnesisRepository, never()).save(any());
    }

    @Test
    void registerThrowsIllegalArgumentWhenPrimaryGoalIsOtherWithoutDescription() {
        PublicRegistrationRequest request = buildRegistrationRequest(
                "(11) 98765-4321",
                "(11) 3333-4444",
                "12970-000",
                "SP",
                PrimaryGoal.OTHER,
                "   ",
                cleanMedicalHistory(),
                "data:image/png;base64,abc123"
        );

        assertThatThrownBy(() -> studentService.register(request, "127.0.0.1", "Agent"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Outros");
    }

    @Test
    void registerRejectsInvalidPhoneZipCodeAndState() {
        PublicRegistrationRequest invalidPhone = buildRegistrationRequest(
                "119876543", "(11) 3333-4444", "12970-000", "SP",
                PrimaryGoal.WEIGHT_LOSS, null, cleanMedicalHistory(), "data:image/png;base64,abc"
        );
        PublicRegistrationRequest invalidEmergency = buildRegistrationRequest(
                "(11) 98765-4321", "123", "12970-000", "SP",
                PrimaryGoal.WEIGHT_LOSS, null, cleanMedicalHistory(), "data:image/png;base64,abc"
        );
        PublicRegistrationRequest invalidZip = buildRegistrationRequest(
                "(11) 98765-4321", "(11) 3333-4444", "1297000", "SP",
                PrimaryGoal.WEIGHT_LOSS, null, cleanMedicalHistory(), "data:image/png;base64,abc"
        );
        PublicRegistrationRequest invalidState = buildRegistrationRequest(
                "(11) 98765-4321", "(11) 3333-4444", "12970-000", "1A",
                PrimaryGoal.WEIGHT_LOSS, null, cleanMedicalHistory(), "data:image/png;base64,abc"
        );

        assertThatThrownBy(() -> studentService.register(invalidPhone, null, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> studentService.register(invalidEmergency, null, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> studentService.register(invalidZip, null, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> studentService.register(invalidState, null, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void registerRejectsInvalidSignatureImage() {
        PublicRegistrationRequest blankSig = buildRegistrationRequest(
                "(11) 98765-4321", "(11) 3333-4444", "12970-000", "SP",
                PrimaryGoal.WEIGHT_LOSS, null, cleanMedicalHistory(), "   "
        );
        PublicRegistrationRequest nonDataImageSig = buildRegistrationRequest(
                "(11) 98765-4321", "(11) 3333-4444", "12970-000", "SP",
                PrimaryGoal.WEIGHT_LOSS, null, cleanMedicalHistory(), "https://example.com/sig.png"
        );
        PublicRegistrationRequest oversizedSig = buildRegistrationRequest(
                "(11) 98765-4321", "(11) 3333-4444", "12970-000", "SP",
                PrimaryGoal.WEIGHT_LOSS, null, cleanMedicalHistory(), "data:image/png;base64," + "a".repeat(500_000)
        );

        assertThatThrownBy(() -> studentService.register(blankSig, null, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> studentService.register(nonDataImageSig, null, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> studentService.register(oversizedSig, null, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void getSummaryAggregatesRepositoryCounts() {
        when(studentRepository.count()).thenReturn(15L);
        when(studentRepository.countByStatus(StudentStatus.NEW)).thenReturn(4L);
        when(studentRepository.countByStatus(StudentStatus.ACTIVE)).thenReturn(9L);
        when(studentRepository.countByStatus(StudentStatus.INACTIVE)).thenReturn(2L);
        when(studentRepository.countWithHealthAlerts()).thenReturn(3L);

        StudentSummaryCountsResponse summary = studentService.getSummary();

        assertThat(summary.total()).isEqualTo(15L);
        assertThat(summary.newCount()).isEqualTo(4L);
        assertThat(summary.activeCount()).isEqualTo(9L);
        assertThat(summary.inactiveCount()).isEqualTo(2L);
        assertThat(summary.withHealthAlertsCount()).isEqualTo(3L);
    }

    @Test
    void listClampsPaginationNormalizesSearchPatternAndMapsLatestAnamnesis() {
        UUID studentWithAnamnesisId = UUID.randomUUID();
        Student s1 = buildStudentEntity(studentWithAnamnesisId, "Maria Silva", "11987654321");
        StudentAnamnesis a1 = buildAnamnesisEntity(UUID.randomUUID(), s1, medicalHistoryWithAlerts());

        UUID studentWithoutAnamnesisId = UUID.randomUUID();
        Student s2 = buildStudentEntity(studentWithoutAnamnesisId, "João Souza", "11911112222");

        when(studentRepository.searchStudents(any(), any(), eq(false), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(s1, s2)));
        when(anamnesisRepository.findLatestByStudentIds(List.of(studentWithAnamnesisId, studentWithoutAnamnesisId)))
                .thenReturn(List.of(a1));

        PagedResponse<StudentListItemResponse> result = studentService.list("(11) 9876", StudentStatus.NEW, false, -2, 500);

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(studentRepository).searchStudents(eq(StudentStatus.NEW), eq("%119876%"), eq(false), pageableCaptor.capture());
        assertThat(pageableCaptor.getValue().getPageNumber()).isEqualTo(0);
        assertThat(pageableCaptor.getValue().getPageSize()).isEqualTo(100);

        assertThat(result.content()).hasSize(2);
        StudentListItemResponse item1 = result.content().get(0);
        assertThat(item1.hasHealthAlerts()).isTrue();
        assertThat(item1.healthAlerts()).isNotEmpty();

        StudentListItemResponse item2 = result.content().get(1);
        assertThat(item2.hasHealthAlerts()).isFalse();
        assertThat(item2.healthAlerts()).isEmpty();
        assertThat(item2.primaryGoal()).isNull();

        studentService.list(" Maria ", null, false, 0, 20);
        verify(studentRepository).searchStudents(eq(null), eq("%maria%"), eq(false), any(Pageable.class));

        studentService.list(null, null, false, 0, 20);
        verify(studentRepository).searchStudents(eq(null), eq("%"), eq(false), any(Pageable.class));
    }

    @Test
    void getDetailReturnsStudentWithAnamnesisAndThrowsWhenNotFound() {
        UUID studentId = UUID.randomUUID();
        Student student = buildStudentEntity(studentId, "Maria Silva", "11987654321");
        StudentAnamnesis anamnesis = buildAnamnesisEntity(UUID.randomUUID(), student, cleanMedicalHistory());

        when(studentRepository.findById(studentId)).thenReturn(Optional.of(student));
        when(anamnesisRepository.findFirstByStudentIdOrderByCreatedAtDesc(studentId)).thenReturn(Optional.of(anamnesis));

        StudentDetailResponse detail = studentService.getDetail(studentId);
        assertThat(detail.id()).isEqualTo(studentId);
        assertThat(detail.fullName()).isEqualTo("Maria Silva");
        assertThat(detail.latestAnamnesis()).isNotNull();
        assertThat(detail.latestAnamnesis().id()).isEqualTo(anamnesis.getId());

        UUID missingId = UUID.randomUUID();
        when(studentRepository.findById(missingId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> studentService.getDetail(missingId))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void updateStudentNormalizesAndRejectsDuplicatePhone() {
        UUID studentId = UUID.randomUUID();
        Student existing = buildStudentEntity(studentId, "Maria Silva", "11987654321");
        when(studentRepository.findById(studentId)).thenReturn(Optional.of(existing));
        when(anamnesisRepository.findFirstByStudentIdOrderByCreatedAtDesc(studentId)).thenReturn(Optional.empty());

        UpdateStudentRequest updateRequest = new UpdateStudentRequest(
                "  Maria Atualizada ",
                LocalDate.of(1995, 5, 10),
                Gender.FEMALE,
                "(11) 99999-8888",
                "  NOVA@EXEMPLO.COM ",
                new PublicRegistrationRequest.AddressData("12970-000", "Rua B", "45", " ", "Centro", "Piracaia", "sp"),
                new PublicRegistrationRequest.EmergencyContact("João", "Irmão", "(11) 4444-5555"),
                StudentStatus.ACTIVE
        );

        when(studentRepository.existsByPhoneAndIdNot("11999998888", studentId)).thenReturn(false);
        when(studentRepository.save(any(Student.class))).thenAnswer(inv -> inv.getArgument(0));

        StudentDetailResponse updated = studentService.updateStudent(studentId, updateRequest);
        assertThat(updated.fullName()).isEqualTo("Maria Atualizada");
        assertThat(updated.phone()).isEqualTo("11999998888");
        assertThat(updated.email()).isEqualTo("nova@exemplo.com");
        assertThat(updated.address().state()).isEqualTo("SP");
        assertThat(updated.status()).isEqualTo(StudentStatus.ACTIVE);

        when(studentRepository.existsByPhoneAndIdNot("11999998888", studentId)).thenReturn(true);
        assertThatThrownBy(() -> studentService.updateStudent(studentId, updateRequest))
                .isInstanceOf(ConflictException.class);

        UUID missingId = UUID.randomUUID();
        when(studentRepository.findById(missingId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> studentService.updateStudent(missingId, updateRequest))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void updateAssessmentUpdatesFieldsAndThrowsWhenAnamnesisMissing() {
        UUID studentId = UUID.randomUUID();
        UUID anamnesisId = UUID.randomUUID();
        Student student = buildStudentEntity(studentId, "Maria Silva", "11987654321");
        StudentAnamnesis anamnesis = buildAnamnesisEntity(anamnesisId, student, cleanMedicalHistory());

        UpdateAssessmentRequest request = new UpdateAssessmentRequest(
                new BigDecimal("63.0"),
                new BigDecimal("168.0"),
                new BigDecimal("21.0"),
                new BigDecimal("29.0"),
                " 110/70 ",
                64,
                "  Ótima evolução  "
        );

        when(studentRepository.findById(studentId)).thenReturn(Optional.of(student));
        when(anamnesisRepository.findByIdAndStudentId(anamnesisId, studentId)).thenReturn(Optional.of(anamnesis));
        when(anamnesisRepository.save(any(StudentAnamnesis.class))).thenAnswer(inv -> inv.getArgument(0));

        StudentDetailResponse result = studentService.updateAssessment(studentId, anamnesisId, request);
        assertThat(result.latestAnamnesis().physicalAssessment().bloodPressure()).isEqualTo("110/70");
        assertThat(result.latestAnamnesis().physicalAssessment().professionalNotes()).isEqualTo("Ótima evolução");
        assertThat(result.latestAnamnesis().physicalAssessment().restingHeartRate()).isEqualTo(64);

        UUID missingAnamnesisId = UUID.randomUUID();
        when(anamnesisRepository.findByIdAndStudentId(missingAnamnesisId, studentId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> studentService.updateAssessment(studentId, missingAnamnesisId, request))
                .isInstanceOf(ResourceNotFoundException.class);

        UUID missingStudentId = UUID.randomUUID();
        when(studentRepository.findById(missingStudentId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> studentService.updateAssessment(missingStudentId, anamnesisId, request))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void updateStatusChangesStatusAndThrowsWhenNotFound() {
        UUID studentId = UUID.randomUUID();
        Student student = buildStudentEntity(studentId, "Maria Silva", "11987654321");
        when(studentRepository.findById(studentId)).thenReturn(Optional.of(student));
        when(anamnesisRepository.findFirstByStudentIdOrderByCreatedAtDesc(studentId)).thenReturn(Optional.empty());
        when(studentRepository.save(any(Student.class))).thenAnswer(inv -> inv.getArgument(0));

        StudentDetailResponse response = studentService.updateStatus(studentId, StudentStatus.INACTIVE);
        assertThat(response.status()).isEqualTo(StudentStatus.INACTIVE);

        UUID missingId = UUID.randomUUID();
        when(studentRepository.findById(missingId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> studentService.updateStatus(missingId, StudentStatus.ACTIVE))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void deleteStudentDeletesExistingAndThrowsWhenNotFound() {
        UUID studentId = UUID.randomUUID();
        when(studentRepository.existsById(studentId)).thenReturn(true);

        studentService.deleteStudent(studentId);
        verify(studentRepository).deleteById(studentId);

        UUID missingId = UUID.randomUUID();
        when(studentRepository.existsById(missingId)).thenReturn(false);
        assertThatThrownBy(() -> studentService.deleteStudent(missingId))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void exportPdfGeneratesResultAndThrowsWhenNotFound() {
        UUID studentId = UUID.fromString("abcdef12-0000-0000-0000-000000000000");
        Student student = buildStudentEntity(studentId, "Maria Silva", "11987654321");
        StudentAnamnesis anamnesis = buildAnamnesisEntity(UUID.randomUUID(), student, cleanMedicalHistory());

        when(studentRepository.findById(studentId)).thenReturn(Optional.of(student));
        when(anamnesisRepository.findFirstByStudentIdOrderByCreatedAtDesc(studentId))
                .thenReturn(Optional.of(anamnesis));

        StudentPdfResult result = studentService.exportPdf(studentId);
        assertThat(result.filename()).isEqualTo("anamnese-maria-silva-abcdef.pdf");
        assertThat(result.content()).startsWith(new byte[]{'%', 'P', 'D', 'F', '-'});

        UUID missingId = UUID.randomUUID();
        when(studentRepository.findById(missingId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> studentService.exportPdf(missingId))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void listAnamnesisHistoryReturnsOrderedItemsAndThrowsWhenStudentMissing() {
        UUID studentId = UUID.randomUUID();
        Student student = buildStudentEntity(studentId, "Maria Silva", "11987654321");

        StudentAnamnesis newer = buildAnamnesisEntity(UUID.randomUUID(), student, medicalHistoryWithAlerts());
        newer.setCreatedAt(Instant.parse("2026-12-12T12:00:00Z"));
        newer.setWeightKg(new BigDecimal("62.8"));
        newer.setHeightCm(new BigDecimal("168.0"));
        newer.setProfessionalNotes("Reavaliação 30 dias");

        StudentAnamnesis older = buildAnamnesisEntity(UUID.randomUUID(), student, medicalHistoryWithAlerts());
        older.setCreatedAt(Instant.parse("2026-11-12T12:00:00Z"));
        older.setWeightKg(new BigDecimal("64.5"));
        older.setHeightCm(new BigDecimal("168.0"));

        when(studentRepository.findById(studentId)).thenReturn(Optional.of(student));
        when(anamnesisRepository.findAllByStudentIdOrderByCreatedAtDesc(studentId))
                .thenReturn(List.of(newer, older));

        List<AnamnesisHistoryItemResponse> history = studentService.listAnamnesisHistory(studentId);
        assertThat(history).hasSize(2);
        assertThat(history.get(0).id()).isEqualTo(newer.getId());
        assertThat(history.get(0).physicalAssessment().weightKg()).isEqualByComparingTo("62.8");
        assertThat(history.get(0).physicalAssessment().professionalNotes()).isEqualTo("Reavaliação 30 dias");
        assertThat(history.get(0).hasHealthAlerts()).isTrue();
        assertThat(history.get(1).id()).isEqualTo(older.getId());
        assertThat(history.get(1).physicalAssessment().weightKg()).isEqualByComparingTo("64.5");

        UUID missingId = UUID.randomUUID();
        when(studentRepository.findById(missingId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> studentService.listAnamnesisHistory(missingId))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void createReassessmentInheritsMedicalAndConsentAndOverridesAssessmentAndGoals() {
        UUID studentId = UUID.randomUUID();
        Student student = buildStudentEntity(studentId, "Maria Silva", "11987654321");
        StudentAnamnesis initial = buildAnamnesisEntity(UUID.randomUUID(), student, medicalHistoryWithAlerts());
        Instant baseCreatedAt = Instant.now().plusSeconds(60);
        initial.setCreatedAt(baseCreatedAt);

        when(studentRepository.findById(studentId)).thenReturn(Optional.of(student));
        when(anamnesisRepository.findFirstByStudentIdOrderByCreatedAtDesc(studentId))
                .thenReturn(Optional.of(initial));
        when(anamnesisRepository.save(any(StudentAnamnesis.class))).thenAnswer(inv -> {
            StudentAnamnesis a = inv.getArgument(0);
            if (a.getId() == null) {
                a.setId(UUID.randomUUID());
            }
            return a;
        });

        CreateReassessmentRequest request = new CreateReassessmentRequest(
                new BigDecimal("62.5"),
                new BigDecimal("168.0"),
                new BigDecimal("20.5"),
                new BigDecimal("28.8"),
                " 115/75 ",
                62,
                "  Evolução consistente  ",
                PrimaryGoal.STRENGTH_GAIN,
                null,
                "Resistência",
                "Superiores",
                " Noites ",
                5
        );

        StudentDetailResponse response = studentService.createReassessment(studentId, request);

        ArgumentCaptor<StudentAnamnesis> captor = ArgumentCaptor.forClass(StudentAnamnesis.class);
        verify(anamnesisRepository).save(captor.capture());
        StudentAnamnesis saved = captor.getValue();

        assertThat(saved.getMedicalHistory()).isSameAs(initial.getMedicalHistory());
        assertThat(saved.getPhysicalActivityHistory()).isSameAs(initial.getPhysicalActivityHistory());
        assertThat(saved.getSignatureImage()).isEqualTo(initial.getSignatureImage());
        assertThat(saved.getSignedAt()).isEqualTo(initial.getSignedAt());
        assertThat(saved.isHasHealthAlerts()).isTrue();
        assertThat(saved.getCreatedAt()).isAfter(baseCreatedAt);

        assertThat(saved.getPrimaryGoal()).isEqualTo(PrimaryGoal.STRENGTH_GAIN);
        assertThat(saved.getSecondaryGoal()).isEqualTo("Resistência");
        assertThat(saved.getFocusBodyArea()).isEqualTo("Superiores");
        assertThat(saved.getWeeklyAvailability()).isEqualTo("Noites");
        assertThat(saved.getIntendedWeeklyFrequency()).isEqualTo((short) 5);
        assertThat(saved.getWeightKg()).isEqualByComparingTo("62.5");
        assertThat(saved.getBloodPressure()).isEqualTo("115/75");
        assertThat(saved.getRestingHeartRate()).isEqualTo((short) 62);
        assertThat(saved.getProfessionalNotes()).isEqualTo("Evolução consistente");

        assertThat(response.latestAnamnesis()).isNotNull();
        assertThat(response.latestAnamnesis().primaryGoal()).isEqualTo(PrimaryGoal.STRENGTH_GAIN);
        assertThat(response.latestAnamnesis().physicalAssessment().weightKg()).isEqualByComparingTo("62.5");
    }

    @Test
    void createReassessmentValidatesEmptyMetricsOtherGoalAndMissingInitialAnamnesis() {
        UUID studentId = UUID.randomUUID();
        Student student = buildStudentEntity(studentId, "Maria Silva", "11987654321");
        StudentAnamnesis initial = buildAnamnesisEntity(UUID.randomUUID(), student, cleanMedicalHistory());

        when(studentRepository.findById(studentId)).thenReturn(Optional.of(student));
        when(anamnesisRepository.findFirstByStudentIdOrderByCreatedAtDesc(studentId))
                .thenReturn(Optional.of(initial));

        CreateReassessmentRequest emptyMetrics = new CreateReassessmentRequest(
                null, null, null, null, "   ", null, "  ",
                null, null, null, null, null, null
        );
        assertThatThrownBy(() -> studentService.createReassessment(studentId, emptyMetrics))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("ao menos uma métrica");

        CreateReassessmentRequest otherWithoutDescription = new CreateReassessmentRequest(
                new BigDecimal("63.0"), null, null, null, null, null, null,
                PrimaryGoal.OTHER, "   ", null, null, null, null
        );
        assertThatThrownBy(() -> studentService.createReassessment(studentId, otherWithoutDescription))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Outros");

        when(anamnesisRepository.findFirstByStudentIdOrderByCreatedAtDesc(studentId))
                .thenReturn(Optional.empty());
        CreateReassessmentRequest validMetrics = new CreateReassessmentRequest(
                new BigDecimal("63.0"), null, null, null, null, null, null,
                null, null, null, null, null, null
        );
        assertThatThrownBy(() -> studentService.createReassessment(studentId, validMetrics))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("anamnese inicial");

        UUID missingId = UUID.randomUUID();
        when(studentRepository.findById(missingId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> studentService.createReassessment(missingId, validMetrics))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void exportStudentDataReturnsFullStudentAndAllAnamnesesAndThrowsWhenMissing() {
        UUID studentId = UUID.fromString("abcdef12-0000-0000-0000-000000000000");
        Student student = buildStudentEntity(studentId, "Maria Silva", "11987654321");

        StudentAnamnesis newer = buildAnamnesisEntity(UUID.randomUUID(), student, medicalHistoryWithAlerts());
        newer.setSignerIp("203.0.113.10");
        newer.setSignerUserAgent("Mozilla/5.0");

        StudentAnamnesis older = buildAnamnesisEntity(UUID.randomUUID(), student, cleanMedicalHistory());
        older.setSignerIp("203.0.113.9");

        when(studentRepository.findById(studentId)).thenReturn(Optional.of(student));
        when(anamnesisRepository.findAllByStudentIdOrderByCreatedAtDesc(studentId))
                .thenReturn(List.of(newer, older));

        StudentDataExportResult result = studentService.exportStudentData(studentId);
        assertThat(result.filename()).isEqualTo("dados-titular-maria-silva-abcdef.json");
        assertThat(result.payload().schemaVersion()).isEqualTo("1.0");
        assertThat(result.payload().legalBasis()).contains("LGPD");
        assertThat(result.payload().student().fullName()).isEqualTo("Maria Silva");
        assertThat(result.payload().anamneses()).hasSize(2);
        assertThat(result.payload().anamneses().get(0).consent().signerIp()).isEqualTo("203.0.113.10");
        assertThat(result.payload().anamneses().get(0).consent().signerUserAgent()).isEqualTo("Mozilla/5.0");
        assertThat(result.payload().anamneses().get(0).healthAlerts()).isNotEmpty();

        UUID missingId = UUID.randomUUID();
        when(studentRepository.findById(missingId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> studentService.exportStudentData(missingId))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void updateStatusAndUpdateStudentTrackInactivatedAtTimestamp() {
        UUID studentId = UUID.randomUUID();
        Student student = buildStudentEntity(studentId, "Maria Silva", "11987654321");
        student.setStatus(StudentStatus.ACTIVE);
        when(studentRepository.findById(studentId)).thenReturn(Optional.of(student));
        when(anamnesisRepository.findFirstByStudentIdOrderByCreatedAtDesc(studentId)).thenReturn(Optional.empty());
        when(studentRepository.existsByPhoneAndIdNot("11987654321", studentId)).thenReturn(false);

        studentService.updateStatus(studentId, StudentStatus.INACTIVE);
        Instant firstInactivatedAt = student.getInactivatedAt();
        assertThat(student.getStatus()).isEqualTo(StudentStatus.INACTIVE);
        assertThat(firstInactivatedAt).isNotNull();

        UpdateStudentRequest keepInactiveReq = new UpdateStudentRequest(
                "Maria Silva",
                LocalDate.of(1995, 5, 10),
                Gender.FEMALE,
                "(11) 98765-4321",
                "maria@exemplo.com",
                new PublicRegistrationRequest.AddressData(
                        "12970-000", "Rua A", "10", null, "Centro", "Piracaia", "SP"
                ),
                new PublicRegistrationRequest.EmergencyContact("João", "Irmão", "(11) 3333-4444"),
                StudentStatus.INACTIVE
        );
        studentService.updateStudent(studentId, keepInactiveReq);
        assertThat(student.getInactivatedAt()).isEqualTo(firstInactivatedAt);

        studentService.updateStatus(studentId, StudentStatus.ACTIVE);
        assertThat(student.getStatus()).isEqualTo(StudentStatus.ACTIVE);
        assertThat(student.getInactivatedAt()).isNull();
    }

    @Test
    void registerPublishesStudentRegisteredEventAfterSaveAndNotOnDuplicatePhone() {
        ApplicationEventPublisher eventPublisher = org.mockito.Mockito.mock(ApplicationEventPublisher.class);
        StudentService serviceWithEvents = new StudentService(
                studentRepository,
                anamnesisRepository,
                new StudentPdfService(),
                null,
                eventPublisher
        );

        stubSaveGeneratingIds();
        MedicalHistory history = medicalHistoryWithAlerts();
        when(studentRepository.existsByPhone("11987654321")).thenReturn(false);

        PublicRegistrationResponse response = serviceWithEvents.register(
                buildRegistrationRequest(
                        "(11) 98765-4321",
                        "(11) 3333-4444",
                        "12970-000",
                        "SP",
                        PrimaryGoal.MUSCLE_HYPERTROPHY,
                        null,
                        history,
                        "data:image/png;base64,abc123"
                ),
                "127.0.0.1",
                "JUnit"
        );

        ArgumentCaptor<StudentRegisteredEvent> eventCaptor = ArgumentCaptor.forClass(StudentRegisteredEvent.class);
        verify(eventPublisher).publishEvent(eventCaptor.capture());
        StudentRegisteredEvent published = eventCaptor.getValue();
        assertThat(published.studentId()).isEqualTo(response.studentId());
        assertThat(published.studentFullName()).isEqualTo("Maria Silva");
        assertThat(published.normalizedStudentPhone()).isEqualTo("11987654321");
        assertThat(published.healthAlertsCount()).isEqualTo(HealthAlertExtractor.extractAlerts(history).size());

        org.mockito.Mockito.reset(eventPublisher);
        when(studentRepository.existsByPhone("11987654321")).thenReturn(true);
        assertThatThrownBy(() -> serviceWithEvents.register(
                buildRegistrationRequest(
                        "(11) 98765-4321",
                        "(11) 3333-4444",
                        "12970-000",
                        "SP",
                        PrimaryGoal.MUSCLE_HYPERTROPHY,
                        null,
                        history,
                        "data:image/png;base64,abc123"
                ),
                "127.0.0.1",
                "JUnit"
        )).isInstanceOf(ConflictException.class);
        verify(eventPublisher, never()).publishEvent(any());
    }

    private void stubSaveGeneratingIds() {
        when(studentRepository.save(any(Student.class))).thenAnswer(inv -> {
            Student s = inv.getArgument(0);
            if (s.getId() == null) {
                s.setId(UUID.randomUUID());
            }
            return s;
        });
        when(anamnesisRepository.save(any(StudentAnamnesis.class))).thenAnswer(inv -> {
            StudentAnamnesis a = inv.getArgument(0);
            if (a.getId() == null) {
                a.setId(UUID.randomUUID());
            }
            return a;
        });
    }

    private static PublicRegistrationRequest buildRegistrationRequest(
            String phone,
            String emergencyPhone,
            String zipCode,
            String state,
            PrimaryGoal primaryGoal,
            String primaryGoalOther,
            MedicalHistory medicalHistory,
            String signatureImage
    ) {
        return new PublicRegistrationRequest(
                new PublicRegistrationRequest.PersonalData(
                        "  Maria Silva  ",
                        LocalDate.of(1995, 5, 10),
                        Gender.FEMALE,
                        phone,
                        "  Maria@Exemplo.COM ",
                        new PublicRegistrationRequest.AddressData(
                                zipCode, "Rua Principal", "100", "  ", "Centro", "Piracaia", state
                        )
                ),
                new PublicRegistrationRequest.EmergencyContact("João Silva", "Cônjuge", emergencyPhone),
                medicalHistory,
                new PhysicalActivityHistory(
                        true, "2 anos", true, "Musculação", 3, null, YesNoDetail.no()
                ),
                new PublicRegistrationRequest.GoalsAndExpectations(
                        primaryGoal, primaryGoalOther, "Condicionamento", "Pernas", "Manhãs", 4
                ),
                new PublicRegistrationRequest.PhysicalAssessment(
                        new BigDecimal("64.5"),
                        new BigDecimal("168.0"),
                        new BigDecimal("22.5"),
                        new BigDecimal("28.0"),
                        "120/80",
                        68
                ),
                new PublicRegistrationRequest.ConsentData(
                        "v1", true, true, "Maria Silva", signatureImage
                )
        );
    }

    private static MedicalHistory cleanMedicalHistory() {
        return new MedicalHistory(
                new MedicalHistory.CurrentConditions(
                        YesNoDetail.no(), YesNoDetail.no(), YesNoDetail.no(), YesNoDetail.no(),
                        YesNoDetail.no(), YesNoDetail.no(), YesNoDetail.no(), YesNoDetail.no(),
                        YesNoDetail.no(), YesNoDetail.no(), YesNoDetail.no()
                ),
                new MedicalHistory.FamilyHistory(false, false, false, YesNoDetail.no(), null),
                new MedicalHistory.LifestyleHabits(false, false, false, SleepQuality.GOOD, new BigDecimal("7.5"), StressLevel.LOW),
                new MedicalHistory.InjuryHistory(
                        YesNoDetail.no(), YesNoDetail.no(), YesNoDetail.no(), YesNoDetail.no(),
                        YesNoDetail.no(), YesNoDetail.no(), YesNoDetail.no(), YesNoDetail.no(),
                        YesNoDetail.no()
                ),
                new MedicalHistory.MedicationsAndCare(false, null, true, false, YesNoDetail.no(), true)
        );
    }

    private static MedicalHistory medicalHistoryWithAlerts() {
        return new MedicalHistory(
                new MedicalHistory.CurrentConditions(
                        YesNoDetail.no(), YesNoDetail.no(), YesNoDetail.no(), YesNoDetail.no(),
                        YesNoDetail.no(), new YesNoDetail(true, "Joelho direito"), YesNoDetail.no(), YesNoDetail.no(),
                        YesNoDetail.no(), YesNoDetail.no(), YesNoDetail.no()
                ),
                new MedicalHistory.FamilyHistory(false, false, false, YesNoDetail.no(), null),
                new MedicalHistory.LifestyleHabits(false, false, false, SleepQuality.GOOD, new BigDecimal("7.0"), StressLevel.LOW),
                new MedicalHistory.InjuryHistory(
                        YesNoDetail.no(), YesNoDetail.no(), YesNoDetail.no(), YesNoDetail.no(),
                        YesNoDetail.no(), YesNoDetail.no(), YesNoDetail.no(), YesNoDetail.no(),
                        YesNoDetail.no()
                ),
                new MedicalHistory.MedicationsAndCare(true, "Losartana", true, false, YesNoDetail.no(), true)
        );
    }

    private static Student buildStudentEntity(UUID id, String fullName, String phone) {
        Student student = new Student();
        student.setId(id);
        student.setFullName(fullName);
        student.setBirthDate(LocalDate.of(1995, 5, 10));
        student.setGender(Gender.FEMALE);
        student.setPhone(phone);
        student.setEmail("maria@exemplo.com");
        student.setAddressZipCode("12970000");
        student.setAddressStreet("Rua A");
        student.setAddressNumber("10");
        student.setAddressNeighborhood("Centro");
        student.setAddressCity("Piracaia");
        student.setAddressState("SP");
        student.setEmergencyContactName("João");
        student.setEmergencyContactRelationship("Irmão");
        student.setEmergencyContactPhone("1133334444");
        student.setStatus(StudentStatus.NEW);
        return student;
    }

    private static StudentAnamnesis buildAnamnesisEntity(UUID id, Student student, MedicalHistory history) {
        List<String> alerts = HealthAlertExtractor.extractAlerts(history);
        StudentAnamnesis anamnesis = new StudentAnamnesis();
        anamnesis.setId(id);
        anamnesis.setStudent(student);
        anamnesis.setMedicalHistory(history);
        anamnesis.setPhysicalActivityHistory(new PhysicalActivityHistory(
                true, "1 ano", true, "Caminhada", 3, null, YesNoDetail.no()
        ));
        anamnesis.setPrimaryGoal(PrimaryGoal.MUSCLE_HYPERTROPHY);
        anamnesis.setWeeklyAvailability("Manhãs");
        anamnesis.setIntendedWeeklyFrequency((short) 4);
        anamnesis.setHasHealthAlerts(!alerts.isEmpty());
        anamnesis.setHealthAlertsCount((short) alerts.size());
        anamnesis.setTermsVersion("v1");
        anamnesis.setTermsAccepted(true);
        anamnesis.setLgpdConsentAccepted(true);
        anamnesis.setSignerName(student.getFullName());
        anamnesis.setSignatureImage("data:image/png;base64,abc");
        anamnesis.setSignedAt(Instant.now());
        return anamnesis;
    }

    @Test
    void updateBillingPlanSavesValidatesAndClearsPlan() {
        UUID studentId = UUID.randomUUID();
        Student student = buildStudentEntity(studentId, "Maria Silva", "11987654321");
        when(studentRepository.findById(studentId)).thenReturn(Optional.of(student));
        when(studentRepository.save(student)).thenReturn(student);
        when(anamnesisRepository.findFirstByStudentIdOrderByCreatedAtDesc(studentId))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> studentService.updateBillingPlan(
                studentId,
                new UpdateStudentBillingPlanRequest("Plano 3x", 35000, null)
        )).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("vencimento");

        StudentDetailResponse saved = studentService.updateBillingPlan(
                studentId,
                new UpdateStudentBillingPlanRequest("  ", 35000, 10)
        );
        assertThat(saved.planName()).isEqualTo("Plano Mensal");
        assertThat(saved.monthlyFeeCents()).isEqualTo(35000);
        assertThat(saved.billingDueDay()).isEqualTo(10);

        StudentDetailResponse cleared = studentService.updateBillingPlan(
                studentId,
                new UpdateStudentBillingPlanRequest(null, null, null)
        );
        assertThat(cleared.planName()).isNull();
        assertThat(cleared.monthlyFeeCents()).isNull();
        assertThat(cleared.billingDueDay()).isNull();
    }
}
