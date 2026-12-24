package com.mkstudio.reminder;

import com.mkstudio.observability.ErrorReporter;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "app.reminders.enabled", havingValue = "true")
public class ReminderScheduler {

    private final ReminderService reminderService;
    private final ErrorReporter errorReporter;

    public ReminderScheduler(ReminderService reminderService, ErrorReporter errorReporter) {
        this.reminderService = reminderService;
        this.errorReporter = errorReporter != null ? errorReporter : ErrorReporter.NOOP;
    }

    @Scheduled(cron = "${app.reminders.cron:0 0 8 * * *}", zone = "${app.reminders.timezone:America/Sao_Paulo}")
    public void runScheduledReminders() {
        try {
            reminderService.runReminders(false);
        } catch (RuntimeException ex) {
            errorReporter.captureException(ex, Map.of("job", "reminders"));
            throw ex;
        }
    }
}
