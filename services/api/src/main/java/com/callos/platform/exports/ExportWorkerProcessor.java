package com.callos.platform.exports;

import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Picks up queued {@link ExportJobEntity} records and sweeps expired export artifacts
 * asynchronously in background/worker mode (EXP-003, EXP-005).
 */
@Component
public class ExportWorkerProcessor {

    private final ExportJobRepository repository;
    private final ExportService exportService;

    public ExportWorkerProcessor(ExportJobRepository repository, ExportService exportService) {
        this.repository = repository;
        this.exportService = exportService;
    }

    public int processPendingJobs() {
        List<ExportJobEntity> queued =
                repository.findTop10ByStatusOrderByCreatedAtAsc(ExportJobStatus.QUEUED);
        int processed = 0;
        for (ExportJobEntity job : queued) {
            exportService.processQueuedJob(job.getId());
            processed++;
        }
        exportService.expireStaleCompletedJobs();
        return processed;
    }

    @Configuration
    @EnableScheduling
    @ConditionalOnProperty(
            name = "app.exports.scheduler-enabled",
            havingValue = "true",
            matchIfMissing = true)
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
