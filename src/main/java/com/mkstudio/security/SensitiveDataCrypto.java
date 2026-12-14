package com.mkstudio.security;

import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

public class SensitiveDataCrypto {

    public static final String ENVELOPE_MARKER = "__enc";
    public static final String ALGORITHM_VERSION = "AES-256-GCM-v1";
    public static final String IV_FIELD = "iv";
    public static final String CIPHERTEXT_FIELD = "ciphertext";

    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int KEY_BYTES = 32;
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final SecretKey primaryKey;
    private final SecretKey previousKey;

    public SensitiveDataCrypto(String primaryKeyBase64, String previousKeyBase64) {
        this.primaryKey = decodeKey(primaryKeyBase64, "app.security.medical-history-encryption-key");
        this.previousKey = decodeKey(previousKeyBase64, "app.security.medical-history-encryption-previous-key");
    }

    public boolean isEncryptionEnabled() {
        return primaryKey != null;
    }

    public static boolean isEncryptedEnvelope(Map<String, Object> raw) {
        return raw != null && raw.get(ENVELOPE_MARKER) != null;
    }

    public Map<String, Object> encrypt(byte[] plaintext) {
        if (primaryKey == null) {
            throw new IllegalStateException("Chave primária de criptografia não configurada.");
        }
        if (plaintext == null) {
            throw new IllegalArgumentException("Conteúdo para criptografia não pode ser nulo.");
        }

        byte[] iv = new byte[IV_BYTES];
        SECURE_RANDOM.nextBytes(iv);

        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, primaryKey, new GCMParameterSpec(TAG_BITS, iv));
            byte[] ciphertext = cipher.doFinal(plaintext);

            Map<String, Object> envelope = new LinkedHashMap<>();
            envelope.put(ENVELOPE_MARKER, ALGORITHM_VERSION);
            envelope.put(IV_FIELD, Base64.getEncoder().encodeToString(iv));
            envelope.put(CIPHERTEXT_FIELD, Base64.getEncoder().encodeToString(ciphertext));
            return envelope;
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Falha ao criptografar dados clínicos.", ex);
        }
    }

    public byte[] decrypt(Map<String, Object> envelope) {
        if (!isEncryptedEnvelope(envelope)) {
            throw new IllegalArgumentException("Envelope criptografado inválido.");
        }
        if (primaryKey == null && previousKey == null) {
            throw new IllegalStateException(
                    "Dados clínicos criptografados encontrados, mas nenhuma chave de descriptografia está configurada."
            );
        }

        Object versionObj = envelope.get(ENVELOPE_MARKER);
        if (!ALGORITHM_VERSION.equals(versionObj)) {
            throw new IllegalStateException("Versão de criptografia não suportada: " + versionObj);
        }

        byte[] iv = decodeField(envelope.get(IV_FIELD), IV_FIELD);
        byte[] ciphertext = decodeField(envelope.get(CIPHERTEXT_FIELD), CIPHERTEXT_FIELD);
        if (iv.length != IV_BYTES || ciphertext.length == 0) {
            throw new IllegalStateException("Envelope criptografado corrompido ou incompleto.");
        }

        if (primaryKey != null) {
            byte[] decrypted = tryDecrypt(primaryKey, iv, ciphertext);
            if (decrypted != null) {
                return decrypted;
            }
        }
        if (previousKey != null) {
            byte[] decrypted = tryDecrypt(previousKey, iv, ciphertext);
            if (decrypted != null) {
                return decrypted;
            }
        }

        throw new IllegalStateException(
                "Não foi possível descriptografar os dados clínicos com as chaves configuradas."
        );
    }

    private static byte[] tryDecrypt(SecretKey key, byte[] iv, byte[] ciphertext) {
        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, ByteBuffer.wrap(iv).array()));
            return cipher.doFinal(ciphertext);
        } catch (GeneralSecurityException ex) {
            return null;
        }
    }

    private static byte[] decodeField(Object value, String fieldName) {
        if (!(value instanceof String encoded) || encoded.isBlank()) {
            throw new IllegalStateException("Campo criptografado ausente ou inválido: " + fieldName);
        }
        try {
            return Base64.getDecoder().decode(encoded);
        } catch (IllegalArgumentException ex) {
            throw new IllegalStateException("Codificação Base64 inválida no campo: " + fieldName, ex);
        }
    }

    private static SecretKey decodeKey(String rawBase64, String propertyName) {
        if (rawBase64 == null || rawBase64.isBlank()) {
            return null;
        }
        final byte[] keyBytes;
        try {
            keyBytes = Base64.getDecoder().decode(rawBase64.trim());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException(propertyName + " deve estar codificada em Base64 válido.");
        }
        if (keyBytes.length != KEY_BYTES) {
            throw new IllegalArgumentException(
                    propertyName + " deve ter exatamente 32 bytes (256 bits) após decodificação Base64."
            );
        }
        return new SecretKeySpec(keyBytes, "AES");
    }
}
