package com.callos.platform.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.callos.platform.api.v1.error.ApiException;
import com.callos.platform.config.StorageProperties;
import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;

class S3CompatibleStorageAdapterTest {

    private static final Clock FIXED_CLOCK =
            Clock.fixed(Instant.parse("2026-12-10T10:15:30Z"), ZoneOffset.UTC);

    private StorageProperties r2Props(boolean pathStyle) {
        return new StorageProperties(
                "r2",
                "",
                "https://acct123.r2.cloudflarestorage.com",
                "callos-private",
                "auto",
                "ak_test_123",
                "sk_secret_456",
                pathStyle);
    }

    @Test
    void validatesRequiredConfigurationAndEndpointScheme() {
        HttpClient client = mock(HttpClient.class);

        assertThatThrownBy(() -> new S3CompatibleStorageAdapter(
                new StorageProperties("r2", "", "", "b", "auto", "ak", "sk", true),
                client,
                FIXED_CLOCK))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("app.storage.endpoint");

        assertThatThrownBy(() -> new S3CompatibleStorageAdapter(
                new StorageProperties("r2", "", "ftp://bad.host", "b", "auto", "ak", "sk", true),
                client,
                FIXED_CLOCK))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("valid http(s) URL");
    }

    @Test
    @SuppressWarnings("unchecked")
    void putsObjectWithAwsSigV4HeadersAndPathStyleUrl() throws Exception {
        HttpClient client = mock(HttpClient.class);
        HttpResponse<byte[]> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(200);
        when(client.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(response);

        S3CompatibleStorageAdapter adapter =
                new S3CompatibleStorageAdapter(r2Props(true), client, FIXED_CLOCK);
        byte[] content = "export,data".getBytes(StandardCharsets.UTF_8);

        adapter.putObject("exports/org 1/job1.csv", content, "text/csv");

        ArgumentCaptor<HttpRequest> captor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(client).send(captor.capture(), any());
        HttpRequest req = captor.getValue();

        assertThat(req.method()).isEqualTo("PUT");
        assertThat(req.uri().toString())
                .isEqualTo("https://acct123.r2.cloudflarestorage.com/callos-private/exports/org%201/job1.csv");
        assertThat(req.headers().firstValue("Content-Type")).contains("text/csv");
        assertThat(req.headers().firstValue("x-amz-date")).contains("20261210T101530Z");
        assertThat(req.headers().firstValue("x-amz-content-sha256"))
                .contains(S3CompatibleStorageAdapter.sha256Hex(content));
        assertThat(req.headers().firstValue("Authorization"))
                .get()
                .satisfies(auth -> assertThat(auth)
                        .startsWith("AWS4-HMAC-SHA256 Credential=ak_test_123/20261210/auto/s3/aws4_request, SignedHeaders=host;x-amz-content-sha256;x-amz-date, Signature="));
    }

    @Test
    @SuppressWarnings("unchecked")
    void supportsVirtualHostStyleAndReadsAndDeletesSafely() throws Exception {
        HttpClient client = mock(HttpClient.class);
        byte[] payload = "audio-bytes".getBytes(StandardCharsets.UTF_8);

        HttpResponse<byte[]> getOk = mock(HttpResponse.class);
        when(getOk.statusCode()).thenReturn(200);
        when(getOk.body()).thenReturn(payload);

        HttpResponse<byte[]> deleteNotFound = mock(HttpResponse.class);
        when(deleteNotFound.statusCode()).thenReturn(404);

        HttpResponse<byte[]> getNotFound = mock(HttpResponse.class);
        when(getNotFound.statusCode()).thenReturn(404);

        when(client.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(getOk, deleteNotFound, getNotFound);

        S3CompatibleStorageAdapter adapter =
                new S3CompatibleStorageAdapter(r2Props(false), client, FIXED_CLOCK);

        assertThat(adapter.getObject("recordings/org-1/call-1.mp3")).isEqualTo(payload);

        ArgumentCaptor<HttpRequest> captor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(client).send(captor.capture(), any());
        assertThat(captor.getValue().uri().toString())
                .isEqualTo("https://callos-private.acct123.r2.cloudflarestorage.com/recordings/org-1/call-1.mp3");

        // 404 delete is idempotent
        adapter.deleteObject("recordings/org-1/call-1.mp3");

        // 404 get maps to clean 404 ApiException
        assertThatThrownBy(() -> adapter.getObject("recordings/org-1/missing.mp3"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
                    assertThat(apiEx.getCode()).isEqualTo("STORAGE_OBJECT_NOT_FOUND");
                });
    }

    @Test
    @SuppressWarnings("unchecked")
    void blocksPathTraversalBeforeCallingRemoteAndMapsIoErrors() throws Exception {
        HttpClient client = mock(HttpClient.class);
        S3CompatibleStorageAdapter adapter =
                new S3CompatibleStorageAdapter(r2Props(true), client, FIXED_CLOCK);

        assertThatThrownBy(() -> adapter.getObject("../secrets/key.txt"))
                .isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> adapter.putObject("/absolute/key.txt", new byte[1], "text/plain"))
                .isInstanceOf(SecurityException.class);
        verifyNoInteractions(client);

        when(client.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenThrow(new IOException("network unreachable"));
        assertThatThrownBy(() -> adapter.getObject("exports/org1/job.csv"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY);
                    assertThat(apiEx.getCode()).isEqualTo("STORAGE_REQUEST_FAILED");
                });
    }
}
