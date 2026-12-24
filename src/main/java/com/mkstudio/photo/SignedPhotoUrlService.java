package com.mkstudio.photo;

import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class SignedPhotoUrlService {

    private static final String HMAC_ALGORITHM = "HmacSHA256";

    private final byte[] secretBytes;
    private final long ttlSeconds;
    private final Clock clock;

    @Autowired
    public SignedPhotoUrlService(
            @Value("${app.security.jwt-secret}") String jwtSecret,
            @Value("${app.storage.photos.signed-url-ttl-seconds:300}") long ttlSeconds
    ) {
        this(jwtSecret, ttlSeconds, Clock.systemUTC());
    }

    SignedPhotoUrlService(String jwtSecret, long ttlSeconds, Clock clock) {
        if (jwtSecret == null || jwtSecret.length() < 16) {
            throw new IllegalStateException("Chave de assinatura inválida para URLs de fotos.");
        }
        this.secretBytes = ("photo-url:" + jwtSecret).getBytes(StandardCharsets.UTF_8);
        this.ttlSeconds = Math.max(30, Math.min(3600, ttlSeconds));
        this.clock = clock;
    }

    public SignedUrl createSignedUrl(UUID studentId, UUID photoId) {
        Instant expiresAt = clock.instant().plusSeconds(ttlSeconds);
        long expiresEpoch = expiresAt.getEpochSecond();
        String sig = sign(studentId, photoId, expiresEpoch);
        String url = "/admin/students/" + studentId + "/evolution-photos/" + photoId
                + "/content?expires=" + expiresEpoch + "&sig=" + sig;
        return new SignedUrl(url, expiresAt);
    }

    public boolean verify(UUID studentId, UUID photoId, long expiresEpoch, String signature) {
        if (signature == null || signature.isBlank()) {
            return false;
        }
        if (clock.instant().getEpochSecond() > expiresEpoch) {
            return false;
        }
        String expected = sign(studentId, photoId, expiresEpoch);
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                signature.getBytes(StandardCharsets.UTF_8)
        );
    }

    private String sign(UUID studentId, UUID photoId, long expiresEpoch) {
        String payload = studentId + ":" + photoId + ":" + expiresEpoch;
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(secretBytes, HMAC_ALGORITHM));
            byte[] digest = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (NoSuchAlgorithmException | InvalidKeyException ex) {
            throw new IllegalStateException("Falha ao assinar URL de foto privada.", ex);
        }
    }

    public record SignedUrl(String url, Instant expiresAt) {
    }
}
