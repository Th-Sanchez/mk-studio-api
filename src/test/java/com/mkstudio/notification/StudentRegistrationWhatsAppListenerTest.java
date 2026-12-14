package com.mkstudio.notification;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class StudentRegistrationWhatsAppListenerTest {

    @Mock
    private WhatsAppNotifier whatsAppNotifier;

    @Test
    void sendsOnlyConfirmationWhenNoHealthAlertsExist() {
        StudentRegistrationWhatsAppListener listener = new StudentRegistrationWhatsAppListener(whatsAppNotifier);
        UUID studentId = UUID.randomUUID();

        listener.onStudentRegistered(new StudentRegisteredEvent(studentId, "João Silva", "11912345678", 0));

        verify(whatsAppNotifier).sendStudentRegistrationConfirmation(studentId, "João Silva", "11912345678");
        verify(whatsAppNotifier, never()).sendStudioHealthAlertsNotification(studentId, "João Silva", 0);
        verify(whatsAppNotifier, never()).sendStudioHealthAlertsNotification(studentId, "João Silva", 1);
    }

    @Test
    void sendsConfirmationAndStudioHealthAlertWhenAlertsExistAndIsolatesFailures() {
        StudentRegistrationWhatsAppListener listener = new StudentRegistrationWhatsAppListener(whatsAppNotifier);
        UUID studentId = UUID.randomUUID();

        doThrow(new RuntimeException("falha simulada"))
                .when(whatsAppNotifier)
                .sendStudentRegistrationConfirmation(studentId, "Maria Souza", "11987654321");

        assertThatCode(() -> listener.onStudentRegistered(
                new StudentRegisteredEvent(studentId, "Maria Souza", "11987654321", 2)
        )).doesNotThrowAnyException();

        verify(whatsAppNotifier).sendStudioHealthAlertsNotification(studentId, "Maria Souza", 2);

        doThrow(new RuntimeException("falha alerta"))
                .when(whatsAppNotifier)
                .sendStudioHealthAlertsNotification(studentId, "Maria Souza", 2);

        assertThatCode(() -> listener.onStudentRegistered(
                new StudentRegisteredEvent(studentId, "Maria Souza", "11987654321", 2)
        )).doesNotThrowAnyException();
        verify(whatsAppNotifier, times(2)).sendStudioHealthAlertsNotification(studentId, "Maria Souza", 2);
    }
}
