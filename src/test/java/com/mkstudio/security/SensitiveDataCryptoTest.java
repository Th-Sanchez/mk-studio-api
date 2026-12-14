package com.mkstudio.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.mkstudio.student.SleepQuality;
import com.mkstudio.student.StressLevel;
import com.mkstudio.student.model.MedicalHistory;
import com.mkstudio.student.model.YesNoDetail;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class SensitiveDataCryptoTest {

    private static final String KEY_A = Base64.getEncoder().encodeToString(
            "0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8)
    );
    private static final String KEY_B = Base64.getEncoder().encodeToString(
            "fedcba9876543210fedcba9876543210".getBytes(StandardCharsets.UTF_8)
    );

    @AfterEach
    void resetConverter() {
        MedicalHistoryJsonConverter.resetToDefault();
    }

    @Test
    void encryptsWithDistinctRandomIvsAndSupportsZeroDowntimeKeyRotation() {
        SensitiveDataCrypto oldCrypto = new SensitiveDataCrypto(KEY_A, "");
        byte[] plaintext = "{\"secret\":\"joelho\"}".getBytes(StandardCharsets.UTF_8);

        Map<String, Object> env1 = oldCrypto.encrypt(plaintext);
        Map<String, Object> env2 = oldCrypto.encrypt(plaintext);

        assertThat(SensitiveDataCrypto.isEncryptedEnvelope(env1)).isTrue();
        assertThat(env1.get(SensitiveDataCrypto.ENVELOPE_MARKER)).isEqualTo(SensitiveDataCrypto.ALGORITHM_VERSION);
        assertThat(env1.get(SensitiveDataCrypto.IV_FIELD)).isNotEqualTo(env2.get(SensitiveDataCrypto.IV_FIELD));
        assertThat(env1.get(SensitiveDataCrypto.CIPHERTEXT_FIELD))
                .isNotEqualTo(env2.get(SensitiveDataCrypto.CIPHERTEXT_FIELD));

        SensitiveDataCrypto rotatedCrypto = new SensitiveDataCrypto(KEY_B, KEY_A);
        assertThat(rotatedCrypto.decrypt(env1)).isEqualTo(plaintext);

        Map<String, Object> rotatedEnv = rotatedCrypto.encrypt(plaintext);
        assertThat(oldCrypto.isEncryptionEnabled()).isTrue();
        assertThatThrownBy(() -> oldCrypto.decrypt(rotatedEnv))
                .isInstanceOf(IllegalStateException.class);
        assertThat(rotatedCrypto.decrypt(rotatedEnv)).isEqualTo(plaintext);
    }

    @Test
    void rejectsTamperedCiphertextAndInvalidKeys() {
        SensitiveDataCrypto crypto = new SensitiveDataCrypto(KEY_A, "");
        Map<String, Object> envelope = new LinkedHashMap<>(crypto.encrypt("dado".getBytes(StandardCharsets.UTF_8)));

        String originalCiphertext = (String) envelope.get(SensitiveDataCrypto.CIPHERTEXT_FIELD);
        byte[] bytes = Base64.getDecoder().decode(originalCiphertext);
        bytes[0] = (byte) (bytes[0] ^ 0xFF);
        envelope.put(SensitiveDataCrypto.CIPHERTEXT_FIELD, Base64.getEncoder().encodeToString(bytes));

        assertThatThrownBy(() -> crypto.decrypt(envelope))
                .isInstanceOf(IllegalStateException.class);

        assertThatThrownBy(() -> new SensitiveDataCrypto("not-base64!!!", ""))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Base64");

        String shortKey = Base64.getEncoder().encodeToString("short-key".getBytes(StandardCharsets.UTF_8));
        assertThatThrownBy(() -> new SensitiveDataCrypto(shortKey, ""))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("32 bytes");
    }

    @Test
    void cryptoServiceHandlesEncryptedAndLegacyPlaintextRowsTransparently() {
        ObjectMapper objectMapper = new ObjectMapper();
        MedicalHistoryCryptoService plaintextService = new MedicalHistoryCryptoService(objectMapper, "", "");
        MedicalHistoryCryptoService encryptedService = new MedicalHistoryCryptoService(objectMapper, KEY_A, "");
        MedicalHistory history = sampleMedicalHistory();

        Map<String, Object> legacyJson = plaintextService.toDatabaseJson(history);
        assertThat(SensitiveDataCrypto.isEncryptedEnvelope(legacyJson)).isFalse();
        assertThat(encryptedService.fromDatabaseJson(legacyJson)).isEqualTo(history);

        Map<String, Object> encryptedJson = encryptedService.toDatabaseJson(history);
        assertThat(SensitiveDataCrypto.isEncryptedEnvelope(encryptedJson)).isTrue();
        assertThat(encryptedJson.toString()).doesNotContain("Losartana").doesNotContain("Joelho direito");
        assertThat(encryptedService.fromDatabaseJson(encryptedJson)).isEqualTo(history);

        assertThatThrownBy(() -> plaintextService.fromDatabaseJson(encryptedJson))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("nenhuma chave");
    }

    private static MedicalHistory sampleMedicalHistory() {
        return new MedicalHistory(
                new MedicalHistory.CurrentConditions(
                        YesNoDetail.no(), YesNoDetail.no(), YesNoDetail.no(), YesNoDetail.no(),
                        YesNoDetail.no(), new YesNoDetail(true, "Joelho direito"), YesNoDetail.no(),
                        YesNoDetail.no(), YesNoDetail.no(), YesNoDetail.no(), YesNoDetail.no()
                ),
                new MedicalHistory.FamilyHistory(false, false, false, YesNoDetail.no(), null),
                new MedicalHistory.LifestyleHabits(
                        false, false, false, SleepQuality.GOOD, new BigDecimal("7.5"), StressLevel.LOW
                ),
                new MedicalHistory.InjuryHistory(
                        YesNoDetail.no(), YesNoDetail.no(), YesNoDetail.no(), YesNoDetail.no(),
                        YesNoDetail.no(), YesNoDetail.no(), YesNoDetail.no(), YesNoDetail.no(),
                        YesNoDetail.no()
                ),
                new MedicalHistory.MedicationsAndCare(true, "Losartana", true, false, YesNoDetail.no(), true)
        );
    }
}
