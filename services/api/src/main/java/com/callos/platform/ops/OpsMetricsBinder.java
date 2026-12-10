package com.callos.platform.ops;

import com.callos.platform.exports.ExportJobRepository;
import com.callos.platform.exports.ExportJobStatus;
import com.callos.platform.integrations.WebhookDeliveryRepository;
import com.callos.platform.integrations.WebhookDeliveryStatus;
import com.callos.platform.transcription.TranscriptionJobRepository;
import com.callos.platform.transcription.TranscriptionJobStatus;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PostConstruct;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * Registers operational Micrometer gauges for background queue backlogs and dead-letter webhooks (NFR-OBS-003).
 */
@Component
public class OpsMetricsBinder {

    private final ObjectProvider<MeterRegistry> meterRegistryProvider;
    private final ExportJobRepository exportJobRepository;
    private final TranscriptionJobRepository transcriptionJobRepository;
    private final WebhookDeliveryRepository webhookDeliveryRepository;

    public OpsMetricsBinder(
            ObjectProvider<MeterRegistry> meterRegistryProvider,
            ExportJobRepository exportJobRepository,
            TranscriptionJobRepository transcriptionJobRepository,
            WebhookDeliveryRepository webhookDeliveryRepository) {
        this.meterRegistryProvider = meterRegistryProvider;
        this.exportJobRepository = exportJobRepository;
        this.transcriptionJobRepository = transcriptionJobRepository;
        this.webhookDeliveryRepository = webhookDeliveryRepository;
    }

    @PostConstruct
    void registerGauges() {
        MeterRegistry registry = meterRegistryProvider.getIfAvailable();
        if (registry == null) {
            return;
        }
        Gauge.builder("callos.queue.pending", () -> safeCountExports())
                .description("Queued or processing export jobs")
                .tag("queue", "exports")
                .register(registry);
        Gauge.builder("callos.queue.pending", () -> safeCountTranscriptions())
                .description("Pending, queued, or processing transcription jobs")
                .tag("queue", "transcriptions")
                .register(registry);
        Gauge.builder("callos.queue.pending", () -> safeCountPendingWebhooks())
                .description("Queued, retry-scheduled, or sending webhook deliveries")
                .tag("queue", "webhooks")
                .register(registry);
        Gauge.builder("callos.webhooks.dead_letter.total", () -> safeCountDeadLetters())
                .description("Webhook deliveries currently in DEAD_LETTER state")
                .register(registry);
    }

    private double safeCountExports() {
        try {
            return exportJobRepository.countByStatusIn(
                    List.of(ExportJobStatus.QUEUED, ExportJobStatus.PROCESSING));
        } catch (RuntimeException ex) {
            return 0;
        }
    }

    private double safeCountTranscriptions() {
        try {
            return transcriptionJobRepository.countByStatusIn(List.of(
                    TranscriptionJobStatus.PENDING,
                    TranscriptionJobStatus.QUEUED,
                    TranscriptionJobStatus.PROCESSING));
        } catch (RuntimeException ex) {
            return 0;
        }
    }

    private double safeCountPendingWebhooks() {
        try {
            return webhookDeliveryRepository.countByStatusIn(List.of(
                    WebhookDeliveryStatus.QUEUED,
                    WebhookDeliveryStatus.RETRY_SCHEDULED,
                    WebhookDeliveryStatus.SENDING));
        } catch (RuntimeException ex) {
            return 0;
        }
    }

    private double safeCountDeadLetters() {
        try {
            return webhookDeliveryRepository.countByStatus(WebhookDeliveryStatus.DEAD_LETTER);
        } catch (RuntimeException ex) {
            return 0;
        }
    }
}
