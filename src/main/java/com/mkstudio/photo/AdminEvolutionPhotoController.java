package com.mkstudio.photo;

import com.mkstudio.audit.AuditActor;
import com.mkstudio.photo.dto.EvolutionPhotoResponse;
import com.mkstudio.security.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/admin/students/{studentId}/evolution-photos")
public class AdminEvolutionPhotoController {

    private final EvolutionPhotoService photoService;
    private final ClientIpResolver clientIpResolver;

    public AdminEvolutionPhotoController(
            EvolutionPhotoService photoService,
            ClientIpResolver clientIpResolver
    ) {
        this.photoService = photoService;
        this.clientIpResolver = clientIpResolver;
    }

    @GetMapping
    public List<EvolutionPhotoResponse> list(@PathVariable UUID studentId) {
        return photoService.list(studentId);
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public EvolutionPhotoResponse upload(
            @PathVariable UUID studentId,
            @RequestParam("file") MultipartFile file,
            @RequestParam("takenDate") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate takenDate,
            @RequestParam(value = "angle", defaultValue = "FRONT") EvolutionPhotoAngle angle,
            @RequestParam(value = "notes", required = false) String notes,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        return photoService.upload(
                studentId,
                file,
                takenDate,
                angle,
                notes,
                actor(authentication, httpRequest)
        );
    }

    @GetMapping("/{photoId}/content")
    public ResponseEntity<byte[]> getContent(
            @PathVariable UUID studentId,
            @PathVariable UUID photoId,
            @RequestParam("expires") long expires,
            @RequestParam("sig") String signature,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        EvolutionPhotoService.PhotoContentResult result = photoService.loadSignedContent(
                studentId,
                photoId,
                expires,
                signature,
                actor(authentication, httpRequest)
        );
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(result.contentType()))
                .header(HttpHeaders.CACHE_CONTROL, "private, no-store, max-age=0")
                .header(HttpHeaders.PRAGMA, "no-cache")
                .header("X-Content-Type-Options", "nosniff")
                .body(result.content());
    }

    @DeleteMapping("/{photoId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
            @PathVariable UUID studentId,
            @PathVariable UUID photoId,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        photoService.delete(studentId, photoId, actor(authentication, httpRequest));
    }

    private AuditActor actor(Authentication authentication, HttpServletRequest request) {
        return AuditActor.from(
                authentication,
                clientIpResolver.resolve(request),
                request.getHeader("User-Agent")
        );
    }
}
