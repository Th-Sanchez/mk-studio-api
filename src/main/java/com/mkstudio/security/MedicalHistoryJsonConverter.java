package com.mkstudio.security;

import com.mkstudio.student.model.MedicalHistory;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import java.util.Map;

@Converter
public class MedicalHistoryJsonConverter implements AttributeConverter<MedicalHistory, Map<String, Object>> {

    private static volatile MedicalHistoryCryptoService cryptoService =
            MedicalHistoryCryptoService.createPlaintextDefault();

    public static void registerCryptoService(MedicalHistoryCryptoService service) {
        cryptoService = service != null ? service : MedicalHistoryCryptoService.createPlaintextDefault();
    }

    public static void resetToDefault() {
        cryptoService = MedicalHistoryCryptoService.createPlaintextDefault();
    }

    @Override
    public Map<String, Object> convertToDatabaseColumn(MedicalHistory attribute) {
        return cryptoService.toDatabaseJson(attribute);
    }

    @Override
    public MedicalHistory convertToEntityAttribute(Map<String, Object> dbData) {
        return cryptoService.fromDatabaseJson(dbData);
    }
}
