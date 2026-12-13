package com.mkstudio.retention;

import com.mkstudio.audit.AuditActor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "app.retention.auto-purge-enabled", havingValue = "true")
public class DataRetentionScheduler {

    private final DataRetentionService dataRetentionService;

    public DataRetentionScheduler(DataRetentionService dataRetentionService) {
        this.dataRetentionService = dataRetentionService;
    }

    @Scheduled(cron = "${app.retention.cron:0 0 3 * * *}", zone = "America/Sao_Paulo")
    public void runScheduledPurge() {
        dataRetentionService.execute(false, AuditActor.system("Política de Retenção LGPD"));
    }
}
