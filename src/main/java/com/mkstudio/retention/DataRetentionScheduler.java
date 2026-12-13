package com.mkstudio.retention;

import com.mkstudio.audit.AuditActor;
import com.mkstudio.observability.ErrorReporter;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "app.retention.auto-purge-enabled", havingValue = "true")
public class DataRetentionScheduler {

    private final DataRetentionService dataRetentionService;
    private final ErrorReporter errorReporter;

    public DataRetentionScheduler(
            DataRetentionService dataRetentionService,
            ErrorReporter errorReporter
    ) {
        this.dataRetentionService = dataRetentionService;
        this.errorReporter = errorReporter != null ? errorReporter : ErrorReporter.NOOP;
    }

    @Scheduled(cron = "${app.retention.cron:0 0 3 * * *}", zone = "America/Sao_Paulo")
    public void runScheduledPurge() {
        try {
            dataRetentionService.execute(false, AuditActor.system("Política de Retenção LGPD"));
        } catch (RuntimeException ex) {
            errorReporter.captureException(ex, Map.of("job", "data_retention"));
            throw ex;
        }
    }
}
