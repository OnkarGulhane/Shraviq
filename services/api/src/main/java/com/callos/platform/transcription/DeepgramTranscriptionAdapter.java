package com.callos.platform.transcription;

import com.callos.platform.config.TranscriptionProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Deepgram STT HTTP adapter behind {@link TranscriptionPort} (TBD-006, ADR-008).
 */
@Component
@ConditionalOnProperty(name = "app.transcription.provider", havingValue = "deepgram")
public class DeepgramTranscriptionAdapter implements TranscriptionPort {

    private static final Logger log = LoggerFactory.getLogger(DeepgramTranscriptionAdapter.class);

    private final TranscriptionProperties properties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    @Autowired
    public DeepgramTranscriptionAdapter(
            TranscriptionProperties properties, ObjectMapper objectMapper) {
        this(
                properties,
                objectMapper,
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build());
    }

    DeepgramTranscriptionAdapter(
            TranscriptionProperties properties, ObjectMapper objectMapper, HttpClient httpClient) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.httpClient = httpClient;
        if (properties.deepgramApiKey().isBlank()) {
            throw new IllegalStateException(
                    "app.transcription.deepgram-api-key is required when provider=deepgram");
        }
    }

    @Override
    public String providerName() {
        return "deepgram";
    }

    @Override
    public TranscriptionOutcome transcribe(TranscriptionCommand command) {
        String baseUrl = properties.deepgramBaseUrl().replaceAll("/+$", "");
        String lang = (command.languageCode() == null || command.languageCode().isBlank())
                ? properties.defaultLanguage()
                : command.languageCode();
        String uri = baseUrl
                + "/listen?model="
                + encode(properties.deepgramModel())
                + "&language="
                + encode(lang)
                + "&smart_format=true&utterances=true&diarize=true";

        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(uri))
                    .timeout(Duration.ofSeconds(60))
                    .header("Authorization", "Token " + properties.deepgramApiKey())
                    .header("Content-Type", command.contentType())
                    .POST(HttpRequest.BodyPublishers.ofByteArray(command.audioBytes()))
                    .build();

            HttpResponse<String> response =
                    httpClient.send(request, HttpResponse.BodyHandlers.ofString());

            int status = response.statusCode();
            if (status < 200 || status >= 300) {
                log.warn("Deepgram failure status={} jobId={}", status, command.jobId());
                return TranscriptionPort.httpFailureOutcome("Deepgram", status);
            }

            return parseResponse(response.body(), lang);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return new TranscriptionOutcome.Failed(
                    "PROVIDER_INTERRUPTED", "Deepgram request interrupted", true);
        } catch (IOException ex) {
            log.warn("Deepgram network IO failure jobId={}", command.jobId(), ex);
            return new TranscriptionOutcome.Failed(
                    "PROVIDER_TIMEOUT", "Network error calling Deepgram STT", true);
        }
    }

    private TranscriptionOutcome parseResponse(String body, String fallbackLang) throws IOException {
        JsonNode root = objectMapper.readTree(body);
        JsonNode results = root.path("results");
        JsonNode channels = results.path("channels");
        JsonNode firstAlt = (channels.isArray() && !channels.isEmpty())
                ? channels.get(0).path("alternatives").path(0)
                : objectMapper.createObjectNode();

        String transcript = firstAlt.path("transcript").asText("").trim();
        double confidence = firstAlt.path("confidence").asDouble(0.0);

        List<TranscriptSegment> segments = new ArrayList<>();
        JsonNode utterances = results.path("utterances");
        if (utterances.isArray()) {
            for (JsonNode u : utterances) {
                String segText = u.path("transcript").asText("").trim();
                if (!segText.isEmpty()) {
                    String speaker = u.has("speaker")
                            ? "Speaker " + u.path("speaker").asInt()
                            : "Speaker";
                    segments.add(new TranscriptSegment(
                            u.path("start").asDouble(0.0),
                            u.path("end").asDouble(0.0),
                            speaker,
                            segText));
                }
            }
        }

        if (transcript.isEmpty() && segments.isEmpty()) {
            return new TranscriptionOutcome.NoVoice(properties.deepgramModel());
        }
        if (transcript.isEmpty()) {
            transcript = segments.stream()
                    .map(TranscriptSegment::text)
                    .reduce((a, b) -> a + "\n" + b)
                    .orElse("");
        }

        String detectedLang = root.path("metadata").path("language").asText("");
        if (detectedLang.isBlank()) {
            detectedLang = fallbackLang;
        }
        return new TranscriptionOutcome.Completed(
                transcript, segments, detectedLang, properties.deepgramModel(), confidence);
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
