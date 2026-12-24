package com.mkstudio.portal;

import com.mkstudio.notification.WhatsAppNotifier;
import com.mkstudio.student.Student;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Component
public class ResendOrWhatsAppStudentPortalAuthNotifier implements StudentPortalAuthNotifier {

    private static final Logger log = LoggerFactory.getLogger(ResendOrWhatsAppStudentPortalAuthNotifier.class);
    private static final URI RESEND_EMAILS_URI = URI.create("https://api.resend.com/emails");

    private final Environment environment;
    private final WhatsAppNotifier whatsAppNotifier;
    private final String resendApiKey;
    private final String mailFrom;
    private final HttpClient httpClient;

    public ResendOrWhatsAppStudentPortalAuthNotifier(
            Environment environment,
            WhatsAppNotifier whatsAppNotifier,
            @Value("${app.mail.resend-api-key:}") String resendApiKey,
            @Value("${app.mail.from:MK Studio <no-reply@mkstudio.local>}") String mailFrom
    ) {
        this.environment = environment;
        this.whatsAppNotifier = whatsAppNotifier;
        this.resendApiKey = resendApiKey == null ? "" : resendApiKey.trim();
        this.mailFrom = mailFrom;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
    }

    @Override
    public void sendAccessCode(
            Student student,
            StudentAuthChannel channel,
            String otpCode,
            String magicLinkUrl,
            long expirationMinutes
    ) {
        if (channel == StudentAuthChannel.EMAIL) {
            sendByEmail(student, otpCode, magicLinkUrl, expirationMinutes);
            return;
        }
        whatsAppNotifier.sendStudentPortalAccessCode(
                student.getId(),
                student.getFullName(),
                student.getPhone(),
                otpCode,
                magicLinkUrl,
                expirationMinutes
        );
    }

    private void sendByEmail(Student student, String otpCode, String magicLinkUrl, long expirationMinutes) {
        String recipientEmail = student.getEmail();
        if (recipientEmail == null || recipientEmail.isBlank()) {
            log.warn("Tentativa de envio de OTP por e-mail sem e-mail cadastrado: studentId={}.", student.getId());
            return;
        }

        if (resendApiKey.isBlank()) {
            if (isProdProfile()) {
                log.warn(
                        "Código de acesso Portal do Aluno solicitado por e-mail para studentId={}, mas APP_RESEND_API_KEY não está configurada.",
                        student.getId()
                );
            } else {
                log.info(
                        "[DEV] Código de acesso Portal do Aluno para {} (studentId={}, expira em {} min): código={} | link={}",
                        recipientEmail,
                        student.getId(),
                        expirationMinutes,
                        otpCode,
                        magicLinkUrl
                );
            }
            return;
        }

        String displayName = extractFirstName(student.getFullName());
        String textBody = "Olá " + displayName + ",\n\n"
                + "Seu código de acesso ao Portal do Aluno MK STUDIO é: " + otpCode + "\n"
                + "Este código é válido por " + expirationMinutes + " minutos.\n\n"
                + "Você também pode acessar diretamente clicando no link abaixo:\n\n"
                + magicLinkUrl + "\n\n"
                + "Se você não solicitou este acesso, ignore este e-mail.";

        String payload = "{\"from\":" + jsonString(mailFrom)
                + ",\"to\":[" + jsonString(recipientEmail) + "]"
                + ",\"subject\":\"MK STUDIO — Código de acesso ao Portal do Aluno\""
                + ",\"text\":" + jsonString(textBody) + "}";

        HttpRequest request = HttpRequest.newBuilder(RESEND_EMAILS_URI)
                .timeout(Duration.ofSeconds(10))
                .header("Authorization", "Bearer " + resendApiKey)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(payload))
                .build();

        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                log.info("E-mail com código de acesso do Portal do Aluno enviado para studentId={}.", student.getId());
            } else {
                log.error(
                        "Falha ao enviar código de acesso via Resend para studentId={} (HTTP {}).",
                        student.getId(),
                        response.statusCode()
                );
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.error("Envio de código de acesso interrompido para studentId={}.", student.getId());
        } catch (IOException ex) {
            log.error(
                    "Erro de comunicação ao enviar código de acesso para studentId={}: {}",
                    student.getId(),
                    ex.getMessage()
            );
        }
    }

    private boolean isProdProfile() {
        for (String profile : environment.getActiveProfiles()) {
            if ("prod".equalsIgnoreCase(profile)) {
                return true;
            }
        }
        return false;
    }

    private static String extractFirstName(String fullName) {
        if (fullName == null || fullName.isBlank()) {
            return "Aluno";
        }
        String[] parts = fullName.trim().split("\\s+");
        return parts[0].isBlank() ? "Aluno" : parts[0];
    }

    private static String jsonString(String value) {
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
