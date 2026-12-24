package com.mkstudio.reminder;

import com.mkstudio.notification.WhatsAppNotifier;
import com.mkstudio.student.Student;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class DefaultReminderChannelSender implements ReminderChannelSender {

    private static final URI RESEND_EMAILS_URI = URI.create("https://api.resend.com/emails");

    private final WhatsAppNotifier whatsAppNotifier;
    private final String resendApiKey;
    private final String mailFrom;
    private final HttpClient httpClient;

    public DefaultReminderChannelSender(
            WhatsAppNotifier whatsAppNotifier,
            @Value("${app.mail.resend-api-key:}") String resendApiKey,
            @Value("${app.mail.from:MK Studio <no-reply@mkstudio.local>}") String mailFrom
    ) {
        this.whatsAppNotifier = whatsAppNotifier;
        this.resendApiKey = resendApiKey == null ? "" : resendApiKey.trim();
        this.mailFrom = mailFrom;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
    }

    @Override
    public DispatchResult sendToStudent(Student student, ReminderType type, String subject, String message) {
        String phone = student.getPhone();
        if (phone != null && !phone.isBlank()) {
            boolean sent = whatsAppNotifier.sendReminderMessage(student.getId(), phone, message, type.name());
            if (sent) {
                return new DispatchResult(ReminderChannel.WHATSAPP, phone);
            }
        }

        String email = student.getEmail();
        if (email != null && !email.isBlank() && !resendApiKey.isBlank()) {
            sendEmail(email, subject, message);
            return new DispatchResult(ReminderChannel.EMAIL, email);
        }

        throw new IllegalStateException("Nenhum canal disponível para envio de lembrete.");
    }

    @Override
    public DispatchResult sendInternalChurnAlert(Student student, String message) {
        boolean sentWhatsApp = whatsAppNotifier.sendStudioInternalAlert(
                student.getId(),
                message,
                ReminderType.CHURN_RISK_ALERT.name()
        );
        return new DispatchResult(
                sentWhatsApp ? ReminderChannel.WHATSAPP : ReminderChannel.INTERNAL,
                "estúdio"
        );
    }

    private void sendEmail(String recipientEmail, String subject, String textBody) {
        String payload = "{\"from\":" + jsonString(mailFrom)
                + ",\"to\":[" + jsonString(recipientEmail) + "]"
                + ",\"subject\":" + jsonString(subject)
                + ",\"text\":" + jsonString(textBody) + "}";

        HttpRequest request = HttpRequest.newBuilder(RESEND_EMAILS_URI)
                .timeout(Duration.ofSeconds(10))
                .header("Authorization", "Bearer " + resendApiKey)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(payload))
                .build();

        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new IllegalStateException("Resend HTTP " + response.statusCode());
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Envio de e-mail interrompido.", ex);
        } catch (IOException ex) {
            throw new IllegalStateException("Erro ao enviar e-mail: " + ex.getMessage(), ex);
        }
    }

    private static String jsonString(String value) {
        String safe = value == null ? "" : value;
        StringBuilder sb = new StringBuilder(safe.length() + 16);
        sb.append('"');
        for (int i = 0; i < safe.length(); i++) {
            char c = safe.charAt(i);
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
