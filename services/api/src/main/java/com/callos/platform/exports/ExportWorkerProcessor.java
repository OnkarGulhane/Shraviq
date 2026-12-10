package com.callos.platform.exports;

import java.util.List;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Picks up queued {@link ExportJobEntity} records via atomic {@code SKIP LOCKED} claiming
 * and sweeps expired export artifacts asynchronously in worker/local-dev mode
 * (EXP-003, EXP-005, ADR-004).
 */
@Component
public class ExportWorkerProcessor {

    private static final int CLAIM_BATCH_SIZE = 10;

    private final ExportService exportService;

    public ExportWorkerProcessor(ExportService exportService) {
        this.exportService = exportService;
    }

    public int processPendingJobs() {
        List<UUID> claimedIds = exportService.claimQueuedJobIds(CLAIM_BATCH_SIZE);
        int processed = 0;
        for (UUID jobId : claimedIds) {
            exportService.processClaimedJob(jobId);
            processed++;
        }
        exportService.expireStaleCompletedJobs();
        return processed;
    }

    @Configuration
    @EnableScheduling
    @ConditionalOnExpression(
            "!'false'.equalsIgnoreCase('${app.exports.scheduler-enabled:}') "
                    + "and ('worker'.equalsIgnoreCase('${app.mode:api}') "
                    + "or 'true'.equalsIgnoreCase('${app.exports.scheduler-enabled:}'))")
    static class ExportSchedulingConfig {

        private final ExportWorkerProcessor processor;

        ExportSchedulingConfig(ExportWorkerProcessor processor) {
            this.processor = processor;
        }

        @Scheduled(fixedDelay = 3000)
        void pollExportQueue() {
            processor.processPendingJobs();
        }
    }
}
