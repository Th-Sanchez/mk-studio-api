package com.mkstudio.photo;

import com.mkstudio.audit.AuditAction;
import com.mkstudio.audit.AuditActor;
import com.mkstudio.audit.AuditLogService;
import com.mkstudio.common.NormalizationUtils;
import com.mkstudio.common.ResourceNotFoundException;
import com.mkstudio.photo.dto.EvolutionPhotoResponse;
import com.mkstudio.student.Student;
import com.mkstudio.student.StudentRepository;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
public class EvolutionPhotoService {

    private static final Logger log = LoggerFactory.getLogger(EvolutionPhotoService.class);
    public static final long MAX_FILE_SIZE_BYTES = 5L * 1024L * 1024L;
    private static final int MAX_NOTES_LENGTH = 500;
    private static final int MAX_ACTOR_NAME_LENGTH = 120;

    private final StudentRepository studentRepository;
    private final StudentEvolutionPhotoRepository photoRepository;
    private final PhotoStorageService storageService;
    private final SignedPhotoUrlService signedUrlService;
    private final AuditLogService auditLogService;

    public EvolutionPhotoService(
            StudentRepository studentRepository,
            StudentEvolutionPhotoRepository photoRepository,
            PhotoStorageService storageService,
            SignedPhotoUrlService signedUrlService,
            AuditLogService auditLogService
    ) {
        this.studentRepository = studentRepository;
        this.photoRepository = photoRepository;
        this.storageService = storageService;
        this.signedUrlService = signedUrlService;
        this.auditLogService = auditLogService;
    }

    @Transactional(readOnly = true)
    public List<EvolutionPhotoResponse> list(UUID studentId) {
        ensureStudentExists(studentId);
        return photoRepository.findAllByStudentIdOrderByTakenDateDescCreatedAtDesc(studentId)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public EvolutionPhotoResponse upload(
            UUID studentId,
            MultipartFile file,
            LocalDate takenDate,
            EvolutionPhotoAngle angle,
            String notes,
            AuditActor actor
    ) {
        Student student = studentRepository.findById(studentId)
                .orElseThrow(() -> new ResourceNotFoundException("Aluno não encontrado."));

        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Selecione uma imagem válida (JPEG, PNG ou WebP).");
        }
        if (file.getSize() > MAX_FILE_SIZE_BYTES) {
            throw new IllegalArgumentException("A foto deve ter no máximo 5 MB.");
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException ex) {
            throw new UncheckedIOException("Não foi possível ler o arquivo enviado.", ex);
        }

        if (bytes.length == 0 || bytes.length > MAX_FILE_SIZE_BYTES) {
            throw new IllegalArgumentException("A foto deve ter entre 1 byte e 5 MB.");
        }

        DetectedImage detected = detectImageType(bytes);
        if (detected == null) {
            throw new IllegalArgumentException(
                    "Formato de imagem não suportado. Envie um arquivo JPEG, PNG ou WebP válido."
            );
        }

        UUID photoId = UUID.randomUUID();
        String storageKey = studentId + "/" + photoId + detected.extension();
        storageService.save(storageKey, bytes);

        StudentEvolutionPhoto photo = new StudentEvolutionPhoto();
        photo.setId(photoId);
        photo.setStudent(student);
        photo.setTakenDate(takenDate != null ? takenDate : LocalDate.now());
        photo.setAngle(angle != null ? angle : EvolutionPhotoAngle.FRONT);
        photo.setNotes(truncate(NormalizationUtils.trimToNull(notes), MAX_NOTES_LENGTH));
        photo.setContentType(detected.contentType());
        photo.setSizeBytes(bytes.length);
        photo.setStorageKey(storageKey);

        if (actor != null) {
            photo.setUploadedByUserId(actor.userId());
            String actorName = NormalizationUtils.trimToNull(actor.name());
            if (actorName == null) {
                actorName = NormalizationUtils.trimToNull(actor.email());
            }
            photo.setUploadedByName(truncate(actorName, MAX_ACTOR_NAME_LENGTH));
        }

        StudentEvolutionPhoto saved = photoRepository.save(photo);
        auditLogService.record(
                AuditAction.EVOLUTION_PHOTO_UPLOADED,
                studentId,
                null,
                actor,
                "photoId=" + saved.getId() + "; angle=" + saved.getAngle() + "; sizeBytes=" + saved.getSizeBytes()
        );
        return toResponse(saved);
    }

    @Transactional
    public PhotoContentResult loadSignedContent(
            UUID studentId,
            UUID photoId,
            long expires,
            String signature,
            AuditActor actor
    ) {
        if (!signedUrlService.verify(studentId, photoId, expires, signature)) {
            throw new AccessDeniedException("Link temporário de foto inválido ou expirado.");
        }

        StudentEvolutionPhoto photo = photoRepository.findByIdAndStudentId(photoId, studentId)
                .orElseThrow(() -> new ResourceNotFoundException("Foto de evolução não encontrada."));

        byte[] data = storageService.read(photo.getStorageKey());
        auditLogService.record(
                AuditAction.EVOLUTION_PHOTO_VIEWED,
                studentId,
                null,
                actor,
                "photoId=" + photoId + "; angle=" + photo.getAngle()
        );
        return new PhotoContentResult(data, photo.getContentType());
    }

    @Transactional
    public void delete(UUID studentId, UUID photoId, AuditActor actor) {
        StudentEvolutionPhoto photo = photoRepository.findByIdAndStudentId(photoId, studentId)
                .orElseThrow(() -> new ResourceNotFoundException("Foto de evolução não encontrada."));

        storageService.delete(photo.getStorageKey());
        photoRepository.delete(photo);
        auditLogService.record(
                AuditAction.EVOLUTION_PHOTO_DELETED,
                studentId,
                null,
                actor,
                "photoId=" + photoId + "; angle=" + photo.getAngle()
        );
    }

    @Transactional
    public int deleteAllForStudent(UUID studentId) {
        List<StudentEvolutionPhoto> photos =
                photoRepository.findAllByStudentIdOrderByTakenDateDescCreatedAtDesc(studentId);
        int deletedFiles = 0;
        for (StudentEvolutionPhoto photo : photos) {
            try {
                storageService.delete(photo.getStorageKey());
                deletedFiles++;
            } catch (Exception ex) {
                log.warn("Falha ao remover arquivo de foto {} durante exclusão LGPD do aluno {}",
                        photo.getStorageKey(), studentId, ex);
            }
        }
        if (!photos.isEmpty()) {
            photoRepository.deleteAll(photos);
        }
        return deletedFiles;
    }

    private EvolutionPhotoResponse toResponse(StudentEvolutionPhoto photo) {
        SignedPhotoUrlService.SignedUrl signed = signedUrlService.createSignedUrl(
                photo.getStudent().getId(),
                photo.getId()
        );
        return new EvolutionPhotoResponse(
                photo.getId(),
                photo.getStudent().getId(),
                photo.getTakenDate(),
                photo.getAngle(),
                photo.getNotes(),
                photo.getContentType(),
                photo.getSizeBytes(),
                photo.getUploadedByName(),
                photo.getCreatedAt(),
                signed.url(),
                signed.expiresAt()
        );
    }

    private void ensureStudentExists(UUID studentId) {
        if (!studentRepository.existsById(studentId)) {
            throw new ResourceNotFoundException("Aluno não encontrado.");
        }
    }

    static DetectedImage detectImageType(byte[] bytes) {
        if (bytes.length >= 3
                && (bytes[0] & 0xFF) == 0xFF
                && (bytes[1] & 0xFF) == 0xD8
                && (bytes[2] & 0xFF) == 0xFF) {
            return new DetectedImage("image/jpeg", ".jpg");
        }
        if (bytes.length >= 8
                && (bytes[0] & 0xFF) == 0x89
                && bytes[1] == 0x50
                && bytes[2] == 0x4E
                && bytes[3] == 0x47
                && bytes[4] == 0x0D
                && bytes[5] == 0x0A
                && bytes[6] == 0x1A
                && bytes[7] == 0x0A) {
            return new DetectedImage("image/png", ".png");
        }
        if (bytes.length >= 12
                && bytes[0] == 'R'
                && bytes[1] == 'I'
                && bytes[2] == 'F'
                && bytes[3] == 'F'
                && bytes[8] == 'W'
                && bytes[9] == 'E'
                && bytes[10] == 'B'
                && bytes[11] == 'P') {
            return new DetectedImage("image/webp", ".webp");
        }
        return null;
    }

    private static String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
    }

    record DetectedImage(String contentType, String extension) {
    }

    public record PhotoContentResult(byte[] content, String contentType) {
    }
}
