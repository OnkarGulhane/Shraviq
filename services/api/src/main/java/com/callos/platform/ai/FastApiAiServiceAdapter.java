package com.callos.platform.ai;

import com.callos.platform.config.AiProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * HTTP adapter delegating Phase 7 AI extraction to the internal Python FastAPI microservice
 * ({@code services/ai-service}) when {@code app.ai.provider=ai-service} (ADR-012).
 */
@Component
@ConditionalOnProperty(name = "app.ai.provider", havingValue = "ai-service")
public class FastApiAiServiceAdapter implements CallInsightsPort {

    private static final Logger log = LoggerFactory.getLogger(FastApiAiServiceAdapter.class);

    private final AiProperties properties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    @Autowired
    public FastApiAiServiceAdapter(AiProperties properties, ObjectMapper objectMapper) {
        this(
                properties,
                objectMapper,
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build());
    }

    FastApiAiServiceAdapter(
            AiProperties properties, ObjectMapper objectMapper, HttpClient httpClient) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.httpClient = httpClient;
    }

    @Override
    public String providerName() {
        return "ai-service";
    }

    @Override
    public InsightsOutcome extract(ExtractCommand command) {
        String baseUrl = properties.aiServiceBaseUrl().replaceAll("/+$", "");
        try {
            String payload = objectMapper.writeValueAsString(Map.of(
                    "jobId", command.jobId().toString(),
                    "organizationId", command.organizationId().toString(),
                    "recordingId", command.recordingId().toString(),
                    "languageCode", command.languageCode(),
                    "transcriptText", command.transcriptText(),
                    "segments", command.segments()));

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + "/internal/v1/insights/extract"))
                    .timeout(Duration.ofSeconds(45))
                    .header("Content-Type", "application/json")
                    .header("X-Internal-Service-Token", properties.internalServiceToken())
                    .POST(HttpRequest.BodyPublishers.ofString(payload))
                    .build();

            HttpResponse<String> response =
                    httpClient.send(request, HttpResponse.BodyHandlers.ofString());

            int status = response.statusCode();
            if (status == 422) {
                return new InsightsOutcome.Failed(
                        "AI_SCHEMA_VALIDATION_FAILED",
                        "AI service rejected non-compliant or unsafe model output",
                        false);
            }
            if (status < 200 || status >= 300) {
                log.warn("AI service returned status={} jobId={}", status, command.jobId());
                return new InsightsOutcome.Failed(
                        "AI_SERVICE_UNAVAILABLE",
                        "Internal AI service failed (HTTP " + status + ")",
                        status >= 500 || status == 429);
            }

            JsonNode root = objectMapper.readTree(response.body());
            ExtractedInsights parsed =
                    objectMapper.treeToValue(root.path("insights"), ExtractedInsights.class);
            ExtractedInsights validated = AiInsightSecurityGuard.validateStrictOutput(parsed);
            return new InsightsOutcome.Completed(
                    validated,
                    root.path("provider").asText("ai-service"),
                    root.path("modelVersion").asText("unknown"),
                    root.path("promptTemplateVersion")
                            .asText(AiInsightSecurityGuard.PROMPT_TEMPLATE_VERSION),
                    root.path("schemaVersion").asText(AiInsightSecurityGuard.SCHEMA_VERSION));
        } catch (IllegalArgumentException | SecurityException ex) {
            return new InsightsOutcome.Failed(
                    "AI_SCHEMA_VALIDATION_FAILED",
                    "AI output failed backend security validation",
                    false);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return new InsightsOutcome.Failed(
                    "AI_SERVICE_INTERRUPTED", "AI insight request interrupted", true);
        } catch (IOException ex) {
            log.warn("Failed calling AI microservice jobId={}", command.jobId(), ex);
            return new InsightsOutcome.Failed(
                    "AI_SERVICE_UNREACHABLE", "Unable to reach internal AI service", true);
        }
    }
}
