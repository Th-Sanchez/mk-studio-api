package com.mkstudio.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class StudentRegistrationWhatsAppListener {

    private static final Logger log = LoggerFactory.getLogger(StudentRegistrationWhatsAppListener.class);

    private final WhatsAppNotifier whatsAppNotifier;

    public StudentRegistrationWhatsAppListener(WhatsAppNotifier whatsAppNotifier) {
        this.whatsAppNotifier = whatsAppNotifier;
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onStudentRegistered(StudentRegisteredEvent event) {
        try {
            whatsAppNotifier.sendStudentRegistrationConfirmation(
                    event.studentId(),
                    event.studentFullName(),
                    event.normalizedStudentPhone()
            );
        } catch (RuntimeException ex) {
            log.error(
                    "Erro inesperado ao enviar confirmação WhatsApp para studentId={}: {}",
                    event.studentId(),
                    ex.getMessage()
            );
        }

        if (event.healthAlertsCount() > 0) {
            try {
                whatsAppNotifier.sendStudioHealthAlertsNotification(
                        event.studentId(),
                        event.studentFullName(),
                        event.healthAlertsCount()
                );
            } catch (RuntimeException ex) {
                log.error(
                        "Erro inesperado ao enviar alerta de saúde WhatsApp para studentId={}: {}",
                        event.studentId(),
                        ex.getMessage()
                );
            }
        }
    }
}
