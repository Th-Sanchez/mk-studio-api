package com.mkstudio.photo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mkstudio.audit.AuditAction;
import com.mkstudio.audit.AuditActor;
import com.mkstudio.audit.AuditLogService;
import com.mkstudio.photo.dto.EvolutionPhotoResponse;
import com.mkstudio.student.Student;
import com.mkstudio.student.StudentRepository;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;

@ExtendWith(MockitoExtension.class)
class EvolutionPhotoServiceTest {

    private static final byte[] VALID_PNG = new byte[]{
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
            0x00, 0x00, 0x00, 0x0D
    };

    private static final byte[] VALID_JPEG = new byte[]{
            (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x00, 0x10
    };

    @TempDir
    Path tempDir;

    @Mock
    private StudentRepository studentRepository;

    @Mock
    private StudentEvolutionPhotoRepository photoRepository;

    @Mock
    private AuditLogService auditLogService;

    private final AuditActor actor = new AuditActor(
            UUID.randomUUID(),
            "admin@mkstudio.local",
            "Personal MK",
            "127.0.0.1",
            "JUnit"
    );

    @Test
    void rejectsSpoofedNonImageBytesEvenWithImageContentType() {
        UUID studentId = UUID.randomUUID();
        Student student = new Student();
        student.setId(studentId);
        when(studentRepository.findById(studentId)).thenReturn(Optional.of(student));

        LocalPrivatePhotoStorageService storage = new LocalPrivatePhotoStorageService(tempDir.toString());
        SignedPhotoUrlService signer = new SignedPhotoUrlService(
                "test-secret-key-with-plenty-of-length-123",
                300,
                Clock.fixed(Instant.parse("2026-12-23T12:00:00Z"), ZoneOffset.UTC)
        );
        EvolutionPhotoService service = new EvolutionPhotoService(
                studentRepository, photoRepository, storage, signer, auditLogService
        );

        MockMultipartFile fake = new MockMultipartFile(
                "file",
                "fake.jpg",
                "image/jpeg",
                "not a real image".getBytes(StandardCharsets.UTF_8)
        );

        assertThatThrownBy(() -> service.upload(
                studentId, fake, LocalDate.of(2026, 12, 23), EvolutionPhotoAngle.FRONT, null, actor
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("JPEG, PNG ou WebP");
    }

    @Test
    void uploadsValidPngGeneratesSignedUrlAndRejectsTamperedOrExpiredUrls() {
        UUID studentId = UUID.randomUUID();
        Student student = new Student();
        student.setId(studentId);
        when(studentRepository.findById(studentId)).thenReturn(Optional.of(student));
        when(photoRepository.save(any(StudentEvolutionPhoto.class))).thenAnswer(inv -> inv.getArgument(0));

        LocalPrivatePhotoStorageService storage = new LocalPrivatePhotoStorageService(tempDir.toString());
        Instant baseTime = Instant.parse("2026-12-23T12:00:00Z");
        SignedPhotoUrlService signer = new SignedPhotoUrlService(
                "test-secret-key-with-plenty-of-length-123",
                300,
                Clock.fixed(baseTime, ZoneOffset.UTC)
        );
        EvolutionPhotoService service = new EvolutionPhotoService(
                studentRepository, photoRepository, storage, signer, auditLogService
        );

        MockMultipartFile pngFile = new MockMultipartFile("file", "front.png", "image/png", VALID_PNG);
        EvolutionPhotoResponse response = service.upload(
                studentId, pngFile, LocalDate.of(2026, 12, 23), EvolutionPhotoAngle.FRONT, "Avaliação inicial", actor
        );

        assertThat(response.contentType()).isEqualTo("image/png");
        assertThat(response.signedUrl()).contains("/evolution-photos/" + response.id() + "/content?expires=");
        verify(auditLogService).record(
                eq(AuditAction.EVOLUTION_PHOTO_UPLOADED),
                eq(studentId),
                eq(null),
                eq(actor),
                any(String.class)
        );

        // Tampered signature rejected
        assertThatThrownBy(() -> service.loadSignedContent(
                studentId, response.id(), baseTime.plusSeconds(300).getEpochSecond(), "invalid-sig", actor
        )).isInstanceOf(AccessDeniedException.class);

        // Expired timestamp rejected
        assertThatThrownBy(() -> service.loadSignedContent(
                studentId, response.id(), baseTime.minusSeconds(10).getEpochSecond(), "anything", actor
        )).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void deleteAllForStudentRemovesPhysicalFiles() {
        UUID studentId = UUID.randomUUID();
        UUID photoId = UUID.randomUUID();
        String storageKey = studentId + "/" + photoId + ".jpg";

        LocalPrivatePhotoStorageService storage = new LocalPrivatePhotoStorageService(tempDir.toString());
        storage.save(storageKey, VALID_JPEG);
        Path savedFile = tempDir.resolve(storageKey);
        assertThat(Files.exists(savedFile)).isTrue();

        StudentEvolutionPhoto photo = new StudentEvolutionPhoto();
        photo.setId(photoId);
        photo.setStorageKey(storageKey);

        when(photoRepository.findAllByStudentIdOrderByTakenDateDescCreatedAtDesc(studentId))
                .thenReturn(List.of(photo));

        SignedPhotoUrlService signer = new SignedPhotoUrlService(
                "test-secret-key-with-plenty-of-length-123",
                300,
                Clock.systemUTC()
        );
        EvolutionPhotoService service = new EvolutionPhotoService(
                studentRepository, photoRepository, storage, signer, auditLogService
        );

        int removed = service.deleteAllForStudent(studentId);
        assertThat(removed).isEqualTo(1);
        assertThat(Files.exists(savedFile)).isFalse();
    }
}
