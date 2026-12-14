package com.mkstudio.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class WhatsAppCloudOrLogNotifierTest {

    private record CapturedRequest(String path, String authHeader, String contentType, String body) {}

    private HttpServer server;
    private String baseUrl;
    private List<CapturedRequest> capturedRequests;

    @BeforeEach
    void setUp() throws IOException {
        capturedRequests = new CopyOnWriteArrayList<>();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            capturedRequests.add(new CapturedRequest(
                    exchange.getRequestURI().getPath(),
                    exchange.getRequestHeaders().getFirst("Authorization"),
                    exchange.getRequestHeaders().getFirst("Content-Type"),
                    body
            ));
            int status = "/fail-phone/messages".equals(exchange.getRequestURI().getPath()) ? 500 : 200;
            byte[] responseBytes = "{\"messages\":[{\"id\":\"wamid.test\"}]}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, responseBytes.length);
            exchange.getResponseBody().write(responseBytes);
            exchange.close();
        });
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void sendsRegistrationConfirmationToStudentWhenEnabled() {
        UUID studentId = UUID.randomUUID();
        WhatsAppCloudOrLogNotifier notifier = new WhatsAppCloudOrLogNotifier(
                new MockEnvironment(),
                true,
                baseUrl + "/",
                "123456789",
                "secret-token",
                "11999998888",
                "55",
                "https://mkstudio.vercel.app/"
        );

        notifier.sendStudentRegistrationConfirmation(studentId, "Maria Oliveira Silva", "11987654321");

        assertThat(capturedRequests).hasSize(1);
        CapturedRequest request = capturedRequests.get(0);
        assertThat(request.path()).isEqualTo("/123456789/messages");
        assertThat(request.authHeader()).isEqualTo("Bearer secret-token");
        assertThat(request.contentType()).isEqualTo("application/json");
        assertThat(request.body()).contains("\"messaging_product\":\"whatsapp\"");
        assertThat(request.body()).contains("\"to\":\"5511987654321\"");
        assertThat(request.body()).contains("Olá Maria! Recebemos sua ficha de anamnese no MK STUDIO com sucesso.");
    }

    @Test
    void sendsStudioHealthAlertWithoutClinicalDetailsAndSkipsWhenZero() {
        UUID studentId = UUID.randomUUID();
        WhatsAppCloudOrLogNotifier notifier = new WhatsAppCloudOrLogNotifier(
                new MockEnvironment(),
                true,
                baseUrl,
                "123456789",
                "secret-token",
                "(11) 99999-8888",
                "55",
                "https://mkstudio.vercel.app"
        );

        notifier.sendStudioHealthAlertsNotification(studentId, "Carlos Mendes", 0);
        assertThat(capturedRequests).isEmpty();

        notifier.sendStudioHealthAlertsNotification(studentId, "Carlos Mendes", 1);
        notifier.sendStudioHealthAlertsNotification(studentId, "Ana Paula", 3);

        assertThat(capturedRequests).hasSize(2);
        assertThat(capturedRequests.get(0).body()).contains("\"to\":\"5511999998888\"");
        assertThat(capturedRequests.get(0).body()).contains("1 alerta de saúde");
        assertThat(capturedRequests.get(0).body()).contains("https://mkstudio.vercel.app/alunos/" + studentId);
        assertThat(capturedRequests.get(1).body()).contains("3 alertas de saúde");
    }

    @Test
    void skipsHttpCallsWhenDisabledOrMissingCredentialsOrOnServerError() {
        UUID studentId = UUID.randomUUID();

        WhatsAppCloudOrLogNotifier disabledNotifier = new WhatsAppCloudOrLogNotifier(
                new MockEnvironment(),
                false,
                baseUrl,
                "123456789",
                "secret-token",
                "11999998888",
                "55",
                "https://mkstudio.vercel.app"
        );
        disabledNotifier.sendStudentRegistrationConfirmation(studentId, "Maria", "11987654321");
        disabledNotifier.sendStudioHealthAlertsNotification(studentId, "Maria", 2);
        assertThat(capturedRequests).isEmpty();

        WhatsAppCloudOrLogNotifier missingTokenNotifier = new WhatsAppCloudOrLogNotifier(
                new MockEnvironment().withProperty("dummy", "1"),
                true,
                baseUrl,
                "123456789",
                "  ",
                "11999998888",
                "55",
                "https://mkstudio.vercel.app"
        );
        missingTokenNotifier.sendStudentRegistrationConfirmation(studentId, "Maria", "11987654321");
        assertThat(capturedRequests).isEmpty();

        WhatsAppCloudOrLogNotifier failingNotifier = new WhatsAppCloudOrLogNotifier(
                new MockEnvironment(),
                true,
                baseUrl,
                "fail-phone",
                "secret-token",
                "11999998888",
                "55",
                "https://mkstudio.vercel.app"
        );
        assertThatCode(() -> failingNotifier.sendStudentRegistrationConfirmation(studentId, "Maria", "11987654321"))
                .doesNotThrowAnyException();
        assertThat(capturedRequests).hasSize(1);
    }

    @Test
    void formatsAndMasksPhoneNumbersSafely() {
        assertThat(WhatsAppCloudOrLogNotifier.formatRecipientPhone("(11) 98765-4321", "55")).isEqualTo("5511987654321");
        assertThat(WhatsAppCloudOrLogNotifier.formatRecipientPhone("5511987654321", "55")).isEqualTo("5511987654321");
        assertThat(WhatsAppCloudOrLogNotifier.formatRecipientPhone("12345", "55")).isNull();
        assertThat(WhatsAppCloudOrLogNotifier.maskPhone("5511987654321")).isEqualTo("***4321");
        assertThat(WhatsAppCloudOrLogNotifier.maskPhone("123")).isEqualTo("***");
    }
}
