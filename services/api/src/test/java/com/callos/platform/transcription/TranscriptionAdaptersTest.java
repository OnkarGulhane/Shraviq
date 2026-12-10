package com.callos.platform.transcription;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.callos.platform.config.TranscriptionProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

class TranscriptionAdaptersTest {

    @Configuration
    @EnableConfigurationProperties(TranscriptionProperties.class)
    static class BaseConfig {
        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper();
        }
    }

    @Configuration
    static class MockServiceConfig {
        @Bean
        TranscriptionService transcriptionService() {
            return mock(TranscriptionService.class);
        }
    }

    private final ApplicationContextRunner adapterRunner = new ApplicationContextRunner()
            .withUserConfiguration(
                    BaseConfig.class,
                    MockTranscriptionAdapter.class,
                    DeepgramTranscriptionAdapter.class,
                    OpenAiWhisperTranscriptionAdapter.class);

    private final ApplicationContextRunner schedulerRunner = new ApplicationContextRunner()
            .withUserConfiguration(MockServiceConfig.class, TranscriptionWorkerProcessor.class);

    @Test
    void selectsProviderAdaptersAndEnforcesApiKeysAndWorkerIsolation() {
        adapterRunner.run(ctx -> {
            assertThat(ctx).hasSingleBean(MockTranscriptionAdapter.class);
            assertThat(ctx).hasSingleBean(TranscriptionPort.class);
        });

        adapterRunner
                .withPropertyValues(
                        "app.transcription.provider=deepgram",
                        "app.transcription.deepgram-api-key=dg_live_key")
                .run(ctx -> assertThat(ctx).hasSingleBean(DeepgramTranscriptionAdapter.class));

        adapterRunner
                .withPropertyValues(
                        "app.transcription.provider=openai",
                        "app.transcription.openai-api-key=sk_live_key")
                .run(ctx -> assertThat(ctx).hasSingleBean(OpenAiWhisperTranscriptionAdapter.class));

        adapterRunner
                .withPropertyValues("app.transcription.provider=deepgram")
                .run(ctx -> assertThat(ctx).hasFailed());

        schedulerRunner
                .withPropertyValues("app.mode=api")
                .run(ctx -> assertThat(ctx)
                        .doesNotHaveBean(TranscriptionWorkerProcessor.TranscriptionSchedulingConfig.class));
        schedulerRunner
                .withPropertyValues("app.mode=worker")
                .run(ctx -> assertThat(ctx)
                        .hasSingleBean(TranscriptionWorkerProcessor.TranscriptionSchedulingConfig.class));
        schedulerRunner
                .withPropertyValues("app.mode=worker", "app.transcription.scheduler-enabled=false")
                .run(ctx -> assertThat(ctx)
                        .doesNotHaveBean(TranscriptionWorkerProcessor.TranscriptionSchedulingConfig.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void parsesDeepgramResponseHandlesNoVoiceAndMapsFailures() throws Exception {
        HttpClient client = mock(HttpClient.class);
        HttpResponse<String> okRes = mock(HttpResponse.class);
        when(okRes.statusCode()).thenReturn(200);
        when(okRes.body()).thenReturn("""
                {
                  "metadata": { "language": "en" },
                  "results": {
                    "channels": [{ "alternatives": [{ "transcript": "Hello pricing team", "confidence": 0.92 }] }],
                    "utterances": [{ "start": 0.1, "end": 1.4, "speaker": 0, "transcript": "Hello pricing team" }]
                  }
                }
                """);

        HttpResponse<String> rateLimitRes = mock(HttpResponse.class);
        when(rateLimitRes.statusCode()).thenReturn(429);

        HttpResponse<String> emptyRes = mock(HttpResponse.class);
        when(emptyRes.statusCode()).thenReturn(200);
        when(emptyRes.body()).thenReturn("""
                { "results": { "channels": [{ "alternatives": [{ "transcript": "  " }] }] } }
                """);

        when(client.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(okRes, rateLimitRes, emptyRes);

        TranscriptionProperties props = new TranscriptionProperties(
                "deepgram", "en", "dg_secret", "https://api.deepgram.com/v1", "nova-2",
                "", "https://api.openai.com/v1", "whisper-1", 3);
        DeepgramTranscriptionAdapter adapter =
                new DeepgramTranscriptionAdapter(props, new ObjectMapper(), client);

        TranscriptionPort.TranscriptionCommand cmd = new TranscriptionPort.TranscriptionCommand(
                UUID.randomUUID(), UUID.randomUUID(), new byte[] { 1, 2, 3 }, "audio/wav", "call.wav", "en");

        TranscriptionPort.TranscriptionOutcome first = adapter.transcribe(cmd);
        assertThat(first).isInstanceOf(TranscriptionPort.TranscriptionOutcome.Completed.class);
        var completed = (TranscriptionPort.TranscriptionOutcome.Completed) first;
        assertThat(completed.transcriptText()).isEqualTo("Hello pricing team");
        assertThat(completed.segments()).hasSize(1);
        assertThat(completed.segments().getFirst().speaker()).isEqualTo("Speaker 0");

        ArgumentCaptor<HttpRequest> reqCaptor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(client).send(reqCaptor.capture(), any());
        assertThat(reqCaptor.getValue().uri().toString())
                .contains("/listen?model=nova-2&language=en&smart_format=true&utterances=true&diarize=true");
        assertThat(reqCaptor.getValue().headers().firstValue("Authorization"))
                .contains("Token dg_secret");

        TranscriptionPort.TranscriptionOutcome second = adapter.transcribe(cmd);
        assertThat(second).isInstanceOf(TranscriptionPort.TranscriptionOutcome.Failed.class);
        assertThat(((TranscriptionPort.TranscriptionOutcome.Failed) second).retryable()).isTrue();

        TranscriptionPort.TranscriptionOutcome third = adapter.transcribe(cmd);
        assertThat(third).isInstanceOf(TranscriptionPort.TranscriptionOutcome.NoVoice.class);
    }

    @Test
    @SuppressWarnings("unchecked")
    void postsOpenAiWhisperMultipartAndHandlesNetworkErrors() throws Exception {
        HttpClient client = mock(HttpClient.class);
        HttpResponse<String> okRes = mock(HttpResponse.class);
        when(okRes.statusCode()).thenReturn(200);
        when(okRes.body()).thenReturn("""
                {
                  "language": "english",
                  "text": "Proposal sent cleanly.",
                  "segments": [{ "start": 0.0, "end": 2.1, "text": "Proposal sent cleanly." }]
                }
                """);

        when(client.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(okRes)
                .thenThrow(new IOException("socket reset"));

        TranscriptionProperties props = new TranscriptionProperties(
                "openai", "en", "", "https://api.deepgram.com/v1", "nova-2",
                "sk_secret", "https://api.openai.com/v1", "whisper-1", 3);
        OpenAiWhisperTranscriptionAdapter adapter =
                new OpenAiWhisperTranscriptionAdapter(props, new ObjectMapper(), client);

        TranscriptionPort.TranscriptionCommand cmd = new TranscriptionPort.TranscriptionCommand(
                UUID.randomUUID(), UUID.randomUUID(), new byte[] { 4, 5, 6 }, "audio/mpeg", "call.mp3", "en");

        TranscriptionPort.TranscriptionOutcome first = adapter.transcribe(cmd);
        assertThat(first).isInstanceOf(TranscriptionPort.TranscriptionOutcome.Completed.class);
        assertThat(((TranscriptionPort.TranscriptionOutcome.Completed) first).modelVersion())
                .isEqualTo("whisper-1");

        TranscriptionPort.TranscriptionOutcome second = adapter.transcribe(cmd);
        assertThat(second).isInstanceOf(TranscriptionPort.TranscriptionOutcome.Failed.class);
        assertThat(((TranscriptionPort.TranscriptionOutcome.Failed) second).category())
                .isEqualTo("PROVIDER_TIMEOUT");

        assertThatThrownBy(() -> new OpenAiWhisperTranscriptionAdapter(
                TranscriptionProperties.defaults(), new ObjectMapper(), client))
                .isInstanceOf(IllegalStateException.class);
    }
}
