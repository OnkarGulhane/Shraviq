package com.callos.platform.recordings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.callos.platform.api.v1.error.ApiException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class AudioValidationServiceTest {

    private final AudioValidationService validator = new AudioValidationService();

    static byte[] sampleWavBytes() {
        return new byte[] {
            'R', 'I', 'F', 'F', 0x24, 0, 0, 0, 'W', 'A', 'V', 'E', 'f', 'm', 't', ' '
        };
    }

    @Test
    void validatesSupportedAudioHeadersExtensionsAndChecksums() {
        assertThat(validator.normalizeAndValidateContentType("audio/x-wav; charset=binary", "call.wav"))
                .isEqualTo("audio/wav");
        assertThat(validator.normalizeAndValidateContentType("audio/mp3", "voice.mp3"))
                .isEqualTo("audio/mpeg");
        assertThat(validator.normalizeAndValidateContentType("audio/x-m4a", "note.m4a"))
                .isEqualTo("audio/m4a");

        byte[] wav = sampleWavBytes();
        String sha = AudioValidationService.computeSha256Hex(wav);
        validator.validateUploadedPayload(wav, "audio/wav", wav.length, sha);

        byte[] mp3 = new byte[] { 'I', 'D', '3', 0x03, 0x00, 0x10 };
        validator.validateUploadedPayload(
                mp3, "audio/mpeg", mp3.length, AudioValidationService.computeSha256Hex(mp3));
    }

    @Test
    void rejectsSpoofedBinarySignaturesWrongChecksumsAndUnsafeFilenames() {
        assertThatThrownBy(() -> validator.normalizeAndValidateContentType("image/png", "call.png"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode())
                        .isEqualTo("UNSUPPORTED_AUDIO_TYPE"));

        assertThatThrownBy(() -> validator.normalizeAndValidateContentType("audio/wav", "call.exe"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode())
                        .isEqualTo("UNSUPPORTED_AUDIO_EXTENSION"));

        byte[] disguisedText = "<script>alert(1)</script>".getBytes(StandardCharsets.UTF_8);
        String textSha = AudioValidationService.computeSha256Hex(disguisedText);
        assertThatThrownBy(() -> validator.validateUploadedPayload(
                disguisedText, "audio/wav", disguisedText.length, textSha))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(apiEx.getCode()).isEqualTo("INVALID_AUDIO_SIGNATURE");
                });

        byte[] wav = sampleWavBytes();
        assertThatThrownBy(() -> validator.validateUploadedPayload(
                wav, "audio/wav", wav.length, "0".repeat(64)))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode())
                        .isEqualTo("AUDIO_CHECKSUM_MISMATCH"));
    }
}
