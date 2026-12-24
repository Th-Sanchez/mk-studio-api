package com.mkstudio.notification;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Component
public class WhatsAppCloudOrLogNotifier implements WhatsAppNotifier {

    private static final Logger log = LoggerFactory.getLogger(WhatsAppCloudOrLogNotifier.class);
    private static final String DEFAULT_API_BASE_URL = "https://graph.facebook.com/v21.0";
    private static final String DEFAULT_FRONTEND_BASE_URL = "http://localhost:5173";

    private final Environment environment;
    private final boolean enabled;
    private final String apiBaseUrl;
    private final String phoneNumberId;
    private final String accessToken;
    private final String studioPhone;
    private final String countryCode;
    private final String frontendBaseUrl;
    private final HttpClient httpClient;

    @Autowired
    public WhatsAppCloudOrLogNotifier(
            Environment environment,
            @Value("${app.whatsapp.enabled:false}") boolean enabled,
            @Value("${app.whatsapp.api-base-url:https://graph.facebook.com/v21.0}") String apiBaseUrl,
            @Value("${app.whatsapp.phone-number-id:}") String phoneNumberId,
            @Value("${app.whatsapp.access-token:}") String accessToken,
            @Value("${app.whatsapp.studio-phone:}") String studioPhone,
            @Value("${app.whatsapp.country-code:55}") String countryCode,
            @Value("${app.frontend.base-url:http://localhost:5173}") String frontendBaseUrl
    ) {
        this.environment = environment;
        this.enabled = enabled;
        this.apiBaseUrl = trimTrailingSlashes(apiBaseUrl, DEFAULT_API_BASE_URL);
        this.phoneNumberId = phoneNumberId == null ? "" : phoneNumberId.trim();
        this.accessToken = accessToken == null ? "" : accessToken.trim();
        this.studioPhone = studioPhone == null ? "" : studioPhone.trim();
        this.countryCode = countryCode == null ? "" : countryCode.replaceAll("\\D", "");
        this.frontendBaseUrl = trimTrailingSlashes(frontendBaseUrl, DEFAULT_FRONTEND_BASE_URL);
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
    }

    @Override
    public void sendStudentRegistrationConfirmation(
            UUID studentId,
            String studentFullName,
            String normalizedStudentPhone
    ) {
        String formattedPhone = formatRecipientPhone(normalizedStudentPhone, countryCode);
        if (formattedPhone == null) {
            log.warn("Telefone inválido para confirmação WhatsApp do aluno studentId={}.", studentId);
            return;
        }

        String firstName = extractFirstName(studentFullName);
        String message = "Olá " + firstName
                + "! Recebemos sua ficha de anamnese no MK STUDIO com sucesso. "
                + "Nossa equipe vai analisar suas informações e entrar em contato em breve.";

        dispatchTextMessage(formattedPhone, message, "confirmação de cadastro", studentId);
    }

    @Override
    public void sendStudioHealthAlertsNotification(
            UUID studentId,
            String studentFullName,
            int healthAlertsCount
    ) {
        if (healthAlertsCount <= 0) {
            return;
        }

        String formattedStudioPhone = formatRecipientPhone(studioPhone, countryCode);
        if (formattedStudioPhone == null) {
            if (enabled || isProdProfile()) {
                log.warn(
                        "Alerta de saúde identificado para studentId={} ({} alerta(s)), mas APP_WHATSAPP_STUDIO_PHONE não está configurado ou é inválido.",
                        studentId,
                        healthAlertsCount
                );
            } else {
                log.info(
                        "[WHATSAPP-DRY-RUN] Alerta de saúde ignorado para studentId={} — APP_WHATSAPP_STUDIO_PHONE não configurado.",
                        studentId
                );
            }
            return;
        }

        String displayName = (studentFullName == null || studentFullName.isBlank())
                ? "Aluno(a)"
                : studentFullName.trim();
        String alertLabel = healthAlertsCount == 1 ? " alerta de saúde" : " alertas de saúde";
        String message = "MK STUDIO — Alerta de saúde: o(a) aluno(a) " + displayName
                + " concluiu o cadastro com " + healthAlertsCount + alertLabel
                + ". Acesse o dossiê completo no painel seguro: "
                + frontendBaseUrl + "/alunos/" + studentId;

        dispatchTextMessage(formattedStudioPhone, message, "alerta de saúde ao estúdio", studentId);
    }

    @Override
    public void sendStudentPortalAccessCode(
            UUID studentId,
            String studentFullName,
            String normalizedStudentPhone,
            String otpCode,
            String magicLinkUrl,
            long expirationMinutes
    ) {
        String formattedPhone = formatRecipientPhone(normalizedStudentPhone, countryCode);
        if (formattedPhone == null) {
            log.warn("Telefone inválido para envio de código de acesso WhatsApp do aluno studentId={}.", studentId);
            return;
        }

        String maskedPhone = maskPhone(formattedPhone);
        if (!enabled || phoneNumberId.isBlank() || accessToken.isBlank()) {
            if (isProdProfile()) {
                log.warn(
                        "Código de acesso Portal do Aluno solicitado para studentId={}, mas integração WhatsApp não está habilitada ou credenciais estão ausentes.",
                        studentId
                );
            } else {
                log.info(
                        "[WHATSAPP-DRY-RUN] Código de acesso Portal do Aluno para {} (studentId={}, expira em {} min): código={} | link={}",
                        maskedPhone,
                        studentId,
                        expirationMinutes,
                        otpCode,
                        magicLinkUrl
                );
            }
            return;
        }

        String firstName = extractFirstName(studentFullName);
        String message = "Olá " + firstName
                + "! Seu código de acesso ao Portal do Aluno MK STUDIO é: " + otpCode
                + " (válido por " + expirationMinutes + " minutos).\n\n"
                + "Você também pode entrar direto pelo link:\n" + magicLinkUrl;

        dispatchTextMessage(formattedPhone, message, "código de acesso do portal", studentId);
    }

    @Override
    public boolean sendReminderMessage(
            UUID studentId,
            String normalizedStudentPhone,
            String message,
            String reminderType
    ) {
        String formattedPhone = formatRecipientPhone(normalizedStudentPhone, countryCode);
        if (formattedPhone == null) {
            throw new IllegalStateException("Telefone inválido para envio de lembrete WhatsApp.");
        }
        return dispatchTextMessageWithResult(formattedPhone, message, reminderType, studentId);
    }

    @Override
    public boolean sendStudioInternalAlert(UUID studentId, String message, String alertType) {
        String formattedStudioPhone = formatRecipientPhone(studioPhone, countryCode);
        if (formattedStudioPhone == null) {
            if (!enabled || !isProdProfile()) {
                log.info("[WHATSAPP-DRY-RUN] Alerta interno ({}) para studentId={} registrado localmente.", alertType, studentId);
                return false;
            }
            throw new IllegalStateException("APP_WHATSAPP_STUDIO_PHONE não configurado.");
        }
        return dispatchTextMessageWithResult(formattedStudioPhone, message, alertType, studentId);
    }

    private boolean dispatchTextMessageWithResult(
            String toDigits,
            String body,
            String notificationType,
            UUID studentId
    ) {
        String maskedPhone = maskPhone(toDigits);
        if (!enabled || phoneNumberId.isBlank() || accessToken.isBlank()) {
            if (isProdProfile()) {
                log.warn(
                        "Integração WhatsApp sem credenciais para {} (studentId={}).",
                        notificationType,
                        studentId
                );
                return false;
            }
            log.info(
                    "[WHATSAPP-DRY-RUN] {} para {} (studentId={}) — integração desabilitada.",
                    notificationType,
                    maskedPhone,
                    studentId
            );
            return true;
        }

        URI messagesUri = URI.create(apiBaseUrl + "/" + phoneNumberId + "/messages");
        String payload = "{\"messaging_product\":\"whatsapp\""
                + ",\"recipient_type\":\"individual\""
                + ",\"to\":" + jsonString(toDigits)
                + ",\"type\":\"text\""
                + ",\"text\":{\"preview_url\":false,\"body\":" + jsonString(body) + "}}";

        HttpRequest request = HttpRequest.newBuilder(messagesUri)
                .timeout(Duration.ofSeconds(10))
                .header("Authorization", "Bearer " + accessToken)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(payload))
                .build();

        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                log.info("Notificação WhatsApp ({}) enviada para {} (studentId={}).", notificationType, maskedPhone, studentId);
                return true;
            }
            throw new IllegalStateException("WhatsApp HTTP " + response.statusCode());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Envio WhatsApp interrompido.", ex);
        } catch (IOException ex) {
            throw new IllegalStateException("Erro de comunicação WhatsApp: " + ex.getMessage(), ex);
        }
    }

    private void dispatchTextMessage(
            String toDigits,
            String body,
            String notificationType,
            UUID studentId
    ) {
        String maskedPhone = maskPhone(toDigits);
        if (!enabled) {
            log.info(
                    "[WHATSAPP-DRY-RUN] {} para {} (studentId={}) — integração desabilitada.",
                    notificationType,
                    maskedPhone,
                    studentId
            );
            return;
        }

        if (phoneNumberId.isBlank() || accessToken.isBlank()) {
            if (isProdProfile()) {
                log.warn(
                        "Integração WhatsApp habilitada para {} (studentId={}), mas APP_WHATSAPP_PHONE_NUMBER_ID ou APP_WHATSAPP_ACCESS_TOKEN não estão configurados.",
                        notificationType,
                        studentId
                );
            } else {
                log.info(
                        "[WHATSAPP-DRY-RUN] Credenciais WhatsApp ausentes para {} (studentId={}, destino={}).",
                        notificationType,
                        studentId,
                        maskedPhone
                );
            }
            return;
        }

        URI messagesUri = URI.create(apiBaseUrl + "/" + phoneNumberId + "/messages");
        String payload = "{\"messaging_product\":\"whatsapp\""
                + ",\"recipient_type\":\"individual\""
                + ",\"to\":" + jsonString(toDigits)
                + ",\"type\":\"text\""
                + ",\"text\":{\"preview_url\":false,\"body\":" + jsonString(body) + "}}";

        HttpRequest request = HttpRequest.newBuilder(messagesUri)
                .timeout(Duration.ofSeconds(10))
                .header("Authorization", "Bearer " + accessToken)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(payload))
                .build();

        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                log.info(
                        "Notificação WhatsApp ({}) enviada com sucesso para {} (studentId={}).",
                        notificationType,
                        maskedPhone,
                        studentId
                );
            } else {
                log.error(
                        "Falha ao enviar notificação WhatsApp ({}) para {} (studentId={}, HTTP {}).",
                        notificationType,
                        maskedPhone,
                        studentId,
                        response.statusCode()
                );
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.error(
                    "Envio de notificação WhatsApp ({}) interrompido para {} (studentId={}).",
                    notificationType,
                    maskedPhone,
                    studentId
            );
        } catch (IOException ex) {
            log.error(
                    "Erro de comunicação ao enviar notificação WhatsApp ({}) para {} (studentId={}): {}",
                    notificationType,
                    maskedPhone,
                    studentId,
                    ex.getMessage()
            );
        }
    }

    static String formatRecipientPhone(String rawPhone, String countryCode) {
        if (rawPhone == null || rawPhone.isBlank()) {
            return null;
        }
        String digits = rawPhone.replaceAll("\\D", "");
        if (digits.length() < 10) {
            return null;
        }
        String normalizedCountryCode = countryCode == null ? "" : countryCode.replaceAll("\\D", "");
        if ((digits.length() == 10 || digits.length() == 11) && !normalizedCountryCode.isEmpty()) {
            return normalizedCountryCode + digits;
        }
        return digits;
    }

    static String maskPhone(String digits) {
        if (digits == null || digits.length() <= 4) {
            return "***";
        }
        return "***" + digits.substring(digits.length() - 4);
    }

    static String extractFirstName(String fullName) {
        if (fullName == null || fullName.isBlank()) {
            return "Aluno";
        }
        String[] parts = fullName.trim().split("\\s+");
        return parts[0].isBlank() ? "Aluno" : parts[0];
    }

    private boolean isProdProfile() {
        for (String profile : environment.getActiveProfiles()) {
            if ("prod".equalsIgnoreCase(profile)) {
                return true;
            }
        }
        return false;
    }

    private static String trimTrailingSlashes(String raw, String fallback) {
        String trimmed = raw == null ? fallback : raw.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed.isEmpty() ? fallback : trimmed;
    }

    static String jsonString(String value) {
        if (value == null) {
            return "null";
        }
        StringBuilder sb = new StringBuilder(value.length() + 16);
        sb.append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        sb.append('"');
        return sb.toString();
    }
}
