package com.callos.platform.transcription;

import com.callos.platform.config.TranscriptionProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * OpenAI Whisper HTTP adapter behind {@link TranscriptionPort} (TBD-006, ADR-008).
 */
@Component
@ConditionalOnProperty(name = "app.transcription.provider", havingValue = "openai")
public class OpenAiWhisperTranscriptionAdapter implements TranscriptionPort {

    private static final Logger log = LoggerFactory.getLogger(OpenAiWhisperTranscriptionAdapter.class);

    private final TranscriptionProperties properties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    @Autowired
    public OpenAiWhisperTranscriptionAdapter(
            TranscriptionProperties properties, ObjectMapper objectMapper) {
        this(
                properties,
                objectMapper,
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build());
    }

    OpenAiWhisperTranscriptionAdapter(
            TranscriptionProperties properties, ObjectMapper objectMapper, HttpClient httpClient) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.httpClient = httpClient;
        if (properties.openaiApiKey().isBlank()) {
            throw new IllegalStateException(
                    "app.transcription.openai-api-key is required when provider=openai");
        }
    }

    @Override
    public String providerName() {
        return "openai";
    }

    @Override
    public TranscriptionOutcome transcribe(TranscriptionCommand command) {
        String baseUrl = properties.openaiBaseUrl().replaceAll("/+$", "");
        String lang = (command.languageCode() == null || command.languageCode().isBlank())
                ? properties.defaultLanguage()
                : command.languageCode();
        String boundary = "----CallosBoundary" + UUID.randomUUID().toString().replace("-", "");

        try {
            byte[] multipartBody = buildMultipartBody(boundary, command, lang);
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + "/audio/transcriptions"))
                    .timeout(Duration.ofSeconds(60))
                    .header("Authorization", "Bearer " + properties.openaiApiKey())
                    .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                    .POST(HttpRequest.BodyPublishers.ofByteArray(multipartBody))
                    .build();

            HttpResponse<String> response =
                    httpClient.send(request, HttpResponse.BodyHandlers.ofString());

            int status = response.statusCode();
            if (status < 200 || status >= 300) {
                log.warn("OpenAI STT failure status={} jobId={}", status, command.jobId());
                return TranscriptionPort.httpFailureOutcome("OpenAI STT", status);
            }

            return parseResponse(response.body(), lang);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return new TranscriptionOutcome.Failed(
                    "PROVIDER_INTERRUPTED", "OpenAI STT request interrupted", true);
        } catch (IOException ex) {
            log.warn("OpenAI STT IO failure jobId={}", command.jobId(), ex);
            return new TranscriptionOutcome.Failed(
                    "PROVIDER_TIMEOUT", "Network error calling OpenAI Whisper", true);
        }
    }

    private TranscriptionOutcome parseResponse(String body, String fallbackLang) throws IOException {
        JsonNode root = objectMapper.readTree(body);
        String text = root.path("text").asText("").trim();
        List<TranscriptSegment> segments = new ArrayList<>();
        JsonNode segNodes = root.path("segments");
        if (segNodes.isArray()) {
            for (JsonNode s : segNodes) {
                String segText = s.path("text").asText("").trim();
                if (!segText.isEmpty()) {
                    segments.add(new TranscriptSegment(
                            s.path("start").asDouble(0.0),
                            s.path("end").asDouble(0.0),
                            "Speaker",
                            segText));
                }
            }
        }
        if (text.isEmpty() && segments.isEmpty()) {
            return new TranscriptionOutcome.NoVoice(properties.openaiModel());
        }
        String detectedLang = root.path("language").asText("");
        if (detectedLang.isBlank()) {
            detectedLang = fallbackLang;
        }
        return new TranscriptionOutcome.Completed(
                text, segments, detectedLang, properties.openaiModel(), 0.90);
    }

    private byte[] buildMultipartBody(
            String boundary, TranscriptionCommand command, String language) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeTextPart(out, boundary, "model", properties.openaiModel());
        writeTextPart(out, boundary, "language", language);
        writeTextPart(out, boundary, "response_format", "verbose_json");

        String safeFile = command.originalFilename().replace("\"", "");
        String header = "--"
                + boundary
                + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\""
                + safeFile
                + "\"\r\nContent-Type: "
                + command.contentType()
                + "\r\n\r\n";
        out.write(header.getBytes(StandardCharsets.UTF_8));
        out.write(command.audioBytes());
        out.write("\r\n".getBytes(StandardCharsets.UTF_8));
        out.write(("--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        return out.toByteArray();
    }

    private static void writeTextPart(
            ByteArrayOutputStream out, String boundary, String name, String value)
            throws IOException {
        String part = "--"
                + boundary
                + "\r\nContent-Disposition: form-data; name=\""
                + name
                + "\"\r\n\r\n"
                + value
                + "\r\n";
        out.write(part.getBytes(StandardCharsets.UTF_8));
    }
}
