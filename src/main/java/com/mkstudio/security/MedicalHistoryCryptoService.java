package com.mkstudio.security;

import com.mkstudio.student.model.MedicalHistory;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

@Component
public class MedicalHistoryCryptoService {

    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};

    private final ObjectMapper objectMapper;
    private final SensitiveDataCrypto crypto;

    @Autowired
    public MedicalHistoryCryptoService(
            ObjectMapper objectMapper,
            @Value("${app.security.medical-history-encryption-key:}") String encryptionKey,
            @Value("${app.security.medical-history-encryption-previous-key:}") String previousEncryptionKey
    ) {
        this.objectMapper = objectMapper;
        this.crypto = new SensitiveDataCrypto(encryptionKey, previousEncryptionKey);
        MedicalHistoryJsonConverter.registerCryptoService(this);
    }

    static MedicalHistoryCryptoService createPlaintextDefault() {
        return new MedicalHistoryCryptoService(new ObjectMapper(), "", "");
    }

    public boolean isEncryptionEnabled() {
        return crypto.isEncryptionEnabled();
    }

    public Map<String, Object> toDatabaseJson(MedicalHistory attribute) {
        if (attribute == null) {
            return null;
        }
        if (crypto.isEncryptionEnabled()) {
            byte[] jsonBytes = objectMapper.writeValueAsBytes(attribute);
            return crypto.encrypt(jsonBytes);
        }
        return objectMapper.convertValue(attribute, MAP_TYPE);
    }

    public MedicalHistory fromDatabaseJson(Map<String, Object> dbData) {
        if (dbData == null) {
            return null;
        }
        if (SensitiveDataCrypto.isEncryptedEnvelope(dbData)) {
            byte[] decryptedJson = crypto.decrypt(dbData);
            return objectMapper.readValue(decryptedJson, MedicalHistory.class);
        }
        return objectMapper.convertValue(dbData, MedicalHistory.class);
    }
}
