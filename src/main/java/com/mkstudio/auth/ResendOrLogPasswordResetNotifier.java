package com.mkstudio.auth;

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
public class ResendOrLogPasswordResetNotifier implements PasswordResetNotifier {

    private static final Logger log = LoggerFactory.getLogger(ResendOrLogPasswordResetNotifier.class);
    private static final URI RESEND_EMAILS_URI = URI.create("https://api.resend.com/emails");

    private final Environment environment;
    private final String resendApiKey;
    private final String mailFrom;
    private final HttpClient httpClient;

    public ResendOrLogPasswordResetNotifier(
            Environment environment,
            @Value("${app.mail.resend-api-key:}") String resendApiKey,
            @Value("${app.mail.from:MK Studio <no-reply@mkstudio.local>}") String mailFrom
    ) {
        this.environment = environment;
        this.resendApiKey = resendApiKey == null ? "" : resendApiKey.trim();
        this.mailFrom = mailFrom;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
    }

    @Override
    public void sendResetLink(String recipientEmail, String recipientName, String resetUrl, long expirationMinutes) {
        if (resendApiKey.isBlank()) {
            if (isProdProfile()) {
                log.warn(
                        "Recuperação de senha solicitada para {}, mas APP_RESEND_API_KEY não está configurada.",
                        recipientEmail
                );
            } else {
                log.info(
                        "[DEV] Link de recuperação de senha para {} (expira em {} min): {}",
                        recipientEmail,
                        expirationMinutes,
                        resetUrl
                );
            }
            return;
        }

        String displayName = (recipientName == null || recipientName.isBlank()) ? "Personal" : recipientName.trim();
        String textBody = "Olá " + displayName + ",\n\n"
                + "Recebemos uma solicitação para redefinir sua senha no painel do MK STUDIO.\n"
                + "Acesse o link abaixo (válido por " + expirationMinutes + " minutos):\n\n"
                + resetUrl + "\n\n"
                + "Se você não solicitou esta alteração, ignore este e-mail.";

        String payload = "{\"from\":" + jsonString(mailFrom)
                + ",\"to\":[" + jsonString(recipientEmail) + "]"
                + ",\"subject\":\"MK STUDIO — Redefinição de senha\""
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
                log.info("E-mail de recuperação enviado com sucesso para {}.", recipientEmail);
            } else {
                log.error(
                        "Falha ao enviar e-mail de recuperação via Resend para {} (HTTP {}).",
                        recipientEmail,
                        response.statusCode()
                );
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.error("Envio de e-mail de recuperação interrompido para {}.", recipientEmail);
        } catch (IOException ex) {
            log.error("Erro de comunicação ao enviar e-mail de recuperação para {}: {}", recipientEmail, ex.getMessage());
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
