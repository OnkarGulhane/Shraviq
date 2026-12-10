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
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Direct OpenAI Chat Completions insights extractor with server-side prompt fencing and
 * strict schema/security validation ({@code app.ai.provider=openai}, TBD-006, ASEC-001..005).
 */
@Component
@ConditionalOnProperty(name = "app.ai.provider", havingValue = "openai")
public class OpenAiCallInsightsAdapter implements CallInsightsPort {

    private static final Logger log = LoggerFactory.getLogger(OpenAiCallInsightsAdapter.class);

    private final AiProperties properties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    @Autowired
    public OpenAiCallInsightsAdapter(AiProperties properties, ObjectMapper objectMapper) {
        this(
                properties,
                objectMapper,
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build());
    }

    OpenAiCallInsightsAdapter(
            AiProperties properties, ObjectMapper objectMapper, HttpClient httpClient) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.httpClient = httpClient;
        if (properties.openaiApiKey().isBlank()) {
            throw new IllegalStateException(
                    "app.ai.openai-api-key is required when app.ai.provider=openai");
        }
    }

    @Override
    public String providerName() {
        return "openai";
    }

    @Override
    public InsightsOutcome extract(ExtractCommand command) {
        String baseUrl = properties.openaiBaseUrl().replaceAll("/+$", "");
        String fencedTranscript = AiInsightSecurityGuard.fenceUntrustedTranscript(command.transcriptText());

        try {
            Map<String, Object> bodyMap = Map.of(
                    "model", properties.openaiModel(),
                    "temperature", 0.1,
                    "messages", List.of(
                            Map.of("role", "system", "content", AiInsightSecurityGuard.SYSTEM_INSTRUCTIONS),
                            Map.of("role", "user", "content", fencedTranscript)),
                    "response_format", Map.of(
                            "type", "json_schema",
                            "json_schema", Map.of(
                                    "name", "call_ai_insights",
                                    "strict", true,
                                    "schema", buildJsonSchema())));

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + "/chat/completions"))
                    .timeout(Duration.ofSeconds(45))
                    .header("Authorization", "Bearer " + properties.openaiApiKey())
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(bodyMap)))
                    .build();

            HttpResponse<String> response =
                    httpClient.send(request, HttpResponse.BodyHandlers.ofString());

            int status = response.statusCode();
            if (status < 200 || status >= 300) {
                log.warn("OpenAI insights failed status={} jobId={}", status, command.jobId());
                return new InsightsOutcome.Failed(
                        "AI_PROVIDER_UNAVAILABLE",
                        "OpenAI insights provider failed (HTTP " + status + ")",
                        status == 429 || status >= 500);
            }

            JsonNode root = objectMapper.readTree(response.body());
            String content = root.path("choices").path(0).path("message").path("content").asText("");
            ExtractedInsights parsed = objectMapper.readValue(content, ExtractedInsights.class);
            ExtractedInsights validated = AiInsightSecurityGuard.validateStrictOutput(parsed);
            return new InsightsOutcome.Completed(
                    validated,
                    "openai",
                    properties.openaiModel(),
                    AiInsightSecurityGuard.PROMPT_TEMPLATE_VERSION,
                    AiInsightSecurityGuard.SCHEMA_VERSION);
        } catch (IllegalArgumentException | SecurityException ex) {
            return new InsightsOutcome.Failed(
                    "AI_SCHEMA_VALIDATION_FAILED",
                    "OpenAI output failed schema or security policy validation",
                    false);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return new InsightsOutcome.Failed(
                    "AI_PROVIDER_INTERRUPTED", "OpenAI insights request interrupted", true);
        } catch (IOException ex) {
            log.warn("OpenAI insights IO failure jobId={}", command.jobId(), ex);
            return new InsightsOutcome.Failed(
                    "AI_PROVIDER_TIMEOUT", "Network error calling OpenAI insights", true);
        }
    }

    private static Map<String, Object> buildJsonSchema() {
        Map<String, Object> strArray = Map.of("type", "array", "items", Map.of("type", "string"));
        return Map.of(
                "type", "object",
                "additionalProperties", false,
                "required", List.of(
                        "summary",
                        "conversationPurpose",
                        "customerIntent",
                        "keyTopics",
                        "objections",
                        "commitments",
                        "suggestedNextSteps",
                        "score"),
                "properties", Map.of(
                        "summary", Map.of("type", "string"),
                        "conversationPurpose", Map.of("type", "string"),
                        "customerIntent", Map.of("type", "string"),
                        "keyTopics", strArray,
                        "objections", strArray,
                        "commitments", strArray,
                        "suggestedNextSteps", strArray,
                        "score", Map.of("type", "integer")));
    }
}
