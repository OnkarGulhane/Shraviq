package com.callos.platform.transcription;

import java.util.List;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Claims queued {@link TranscriptionJobEntity} rows via {@code FOR UPDATE SKIP LOCKED}
 * and runs STT transcription asynchronously in worker/local-dev mode (AI-005, ADR-004).
 */
@Component
public class TranscriptionWorkerProcessor {

    private static final int CLAIM_BATCH_SIZE = 10;

    private final TranscriptionService transcriptionService;

    public TranscriptionWorkerProcessor(TranscriptionService transcriptionService) {
        this.transcriptionService = transcriptionService;
    }

    public int processPendingJobs() {
        List<UUID> claimedIds = transcriptionService.claimQueuedJobIds(CLAIM_BATCH_SIZE);
        int processed = 0;
        for (UUID jobId : claimedIds) {
            transcriptionService.processClaimedJob(jobId);
            processed++;
        }
        return processed;
    }

    @Configuration
    @EnableScheduling
    @ConditionalOnExpression(
            "!'false'.equalsIgnoreCase('${app.transcription.scheduler-enabled:}') "
                    + "and ('worker'.equalsIgnoreCase('${app.mode:api}') "
                    + "or 'true'.equalsIgnoreCase('${app.transcription.scheduler-enabled:}'))")
    static class TranscriptionSchedulingConfig {

        private final TranscriptionWorkerProcessor processor;

        TranscriptionSchedulingConfig(TranscriptionWorkerProcessor processor) {
            this.processor = processor;
        }

        @Scheduled(fixedDelay = 3000)
        void pollTranscriptionQueue() {
            processor.processPendingJobs();
        }
    }
}
