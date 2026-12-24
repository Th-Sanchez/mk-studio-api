package com.mkstudio.portal;

import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.Locale;

/**
 * Gera payload estático BR Code (EMVCo / BACEN) para pagamento via Pix Copia e Cola.
 */
public final class PixBrCodeGenerator {

    private PixBrCodeGenerator() {
    }

    public static String generate(
            String pixKey,
            String recipientName,
            String city,
            Integer amountCents,
            String txid
    ) {
        String normalizedKey = pixKey == null ? "" : pixKey.trim();
        if (normalizedKey.isEmpty()) {
            return null;
        }

        String normalizedName = normalizeAscii(recipientName, "MK STUDIO", 25);
        String normalizedCity = normalizeAscii(city, "PIRACAIA", 15);
        String normalizedTxid = normalizeTxid(txid);

        String merchantAccount = tlv("00", "br.gov.bcb.pix") + tlv("01", normalizedKey);
        String additionalData = tlv("05", normalizedTxid);

        StringBuilder payload = new StringBuilder();
        payload.append(tlv("00", "01"));
        payload.append(tlv("26", merchantAccount));
        payload.append(tlv("52", "0000"));
        payload.append(tlv("53", "986"));
        if (amountCents != null && amountCents > 0) {
            int reais = amountCents / 100;
            int centavos = amountCents % 100;
            payload.append(tlv("54", String.format(Locale.ROOT, "%d.%02d", reais, centavos)));
        }
        payload.append(tlv("58", "BR"));
        payload.append(tlv("59", normalizedName));
        payload.append(tlv("60", normalizedCity));
        payload.append(tlv("62", additionalData));
        payload.append("6304");

        String crc = crc16Ccitt(payload.toString());
        return payload.append(crc).toString();
    }

    private static String tlv(String id, String value) {
        return id + String.format(Locale.ROOT, "%02d", value.length()) + value;
    }

    private static String normalizeAscii(String raw, String fallback, int maxLength) {
        String source = (raw == null || raw.isBlank()) ? fallback : raw.trim();
        String withoutAccents = Normalizer.normalize(source, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "");
        String cleaned = withoutAccents.toUpperCase(Locale.ROOT)
                .replaceAll("[^A-Z0-9 .\\-]", "")
                .replaceAll("\\s+", " ")
                .trim();
        if (cleaned.isEmpty()) {
            cleaned = fallback;
        }
        return cleaned.length() > maxLength ? cleaned.substring(0, maxLength).trim() : cleaned;
    }

    private static String normalizeTxid(String raw) {
        if (raw == null || raw.isBlank()) {
            return "MKSTUDIO";
        }
        String cleaned = raw.replaceAll("[^A-Za-z0-9]", "").toUpperCase(Locale.ROOT);
        if (cleaned.isEmpty()) {
            return "MKSTUDIO";
        }
        return cleaned.length() > 25 ? cleaned.substring(0, 25) : cleaned;
    }

    public static String crc16Ccitt(String input) {
        byte[] bytes = input.getBytes(StandardCharsets.UTF_8);
        int crc = 0xFFFF;
        for (byte b : bytes) {
            crc ^= (b & 0xFF) << 8;
            for (int bit = 0; bit < 8; bit++) {
                if ((crc & 0x8000) != 0) {
                    crc = ((crc << 1) ^ 0x1021) & 0xFFFF;
                } else {
                    crc = (crc << 1) & 0xFFFF;
                }
            }
        }
        return String.format(Locale.ROOT, "%04X", crc & 0xFFFF);
    }
}
