package com.callos.platform.integrations;

import java.util.List;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Claims queued and retry-eligible {@link WebhookDeliveryEntity} rows via
 * {@code FOR UPDATE SKIP LOCKED} in worker/local-dev mode (INT-009, SRS §10.3, ADR-004).
 */
@Component
public class WebhookWorkerProcessor {

    private static final int CLAIM_BATCH_SIZE = 20;

    private final WebhookDeliveryService deliveryService;

    public WebhookWorkerProcessor(WebhookDeliveryService deliveryService) {
        this.deliveryService = deliveryService;
    }

    public int processPendingDeliveries() {
        List<UUID> claimedIds = deliveryService.claimDueDeliveryIds(CLAIM_BATCH_SIZE);
        int processed = 0;
        for (UUID deliveryId : claimedIds) {
            deliveryService.processClaimedDelivery(deliveryId);
            processed++;
        }
        return processed;
    }

    @Configuration
    @EnableScheduling
    @ConditionalOnExpression(
            "!'false'.equalsIgnoreCase('${app.integrations.scheduler-enabled:}') "
                    + "and ('worker'.equalsIgnoreCase('${app.mode:api}') "
                    + "or 'true'.equalsIgnoreCase('${app.integrations.scheduler-enabled:}'))")
    static class WebhookSchedulingConfig {

        private final WebhookWorkerProcessor processor;

        WebhookSchedulingConfig(WebhookWorkerProcessor processor) {
            this.processor = processor;
        }

        @Scheduled(fixedDelay = 3000)
        void pollWebhookDeliveries() {
            processor.processPendingDeliveries();
        }
    }
}
