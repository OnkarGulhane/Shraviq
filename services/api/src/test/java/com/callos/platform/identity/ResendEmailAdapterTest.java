package com.callos.platform.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.callos.platform.api.v1.error.ApiException;
import com.callos.platform.config.AppProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;

class ResendEmailAdapterTest {

    private AppProperties resendProperties(String apiKey) {
        return new AppProperties(
                "callos",
                "staging",
                "api",
                "0.1.0",
                "v1",
                "https://app.example.com",
                new AppProperties.CorsProperties(List.of("https://app.example.com")),
                AppProperties.AuthProperties.defaults(),
                new AppProperties.EmailProperties("resend", "noreply@example.com", apiKey, "https://api.resend.com"));
    }

    @Test
    void requiresApiKeyWhenProviderIsResend() {
        HttpClient client = mock(HttpClient.class);
        assertThatThrownBy(() -> new ResendEmailAdapter(resendProperties(""), new ObjectMapper(), client))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("resend-api-key");
    }

    @Test
    @SuppressWarnings("unchecked")
    void postsSanitizedHtmlEmailWithBearerAuth() throws Exception {
        HttpClient client = mock(HttpClient.class);
        HttpResponse<Object> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(200);
        when(client.send(any(HttpRequest.class), any())).thenReturn(response);

        ResendEmailAdapter adapter =
                new ResendEmailAdapter(resendProperties("re_test_key"), new ObjectMapper(), client);

        adapter.sendInvitationEmail(new EmailPort.InvitationEmail(
                "user@example.com",
                "Acme <Script>",
                "EMPLOYEE",
                "https://app.example.com/accept-invite?token=abc"));

        ArgumentCaptor<HttpRequest> requestCaptor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(client).send(requestCaptor.capture(), any());
        HttpRequest sent = requestCaptor.getValue();

        assertThat(sent.uri().toString()).isEqualTo("https://api.resend.com/emails");
        assertThat(sent.headers().firstValue("Authorization")).contains("Bearer re_test_key");
    }

    @Test
    @SuppressWarnings("unchecked")
    void throwsSafeBadGatewayWhenResendFailsOrErrors() throws Exception {
        HttpClient client = mock(HttpClient.class);
        HttpResponse<Object> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(500);
        when(client.send(any(HttpRequest.class), any())).thenReturn(response);

        ResendEmailAdapter adapter =
                new ResendEmailAdapter(resendProperties("re_test_key"), new ObjectMapper(), client);

        assertThatThrownBy(() -> adapter.sendPasswordResetEmail(
                new EmailPort.PasswordResetEmail("u@example.com", "User", "https://app.example.com/reset")))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY));

        when(client.send(any(HttpRequest.class), any())).thenThrow(new IOException("network timeout"));
        assertThatThrownBy(() -> adapter.sendPasswordResetEmail(
                new EmailPort.PasswordResetEmail("u@example.com", "User", "https://app.example.com/reset")))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode()).isEqualTo("EMAIL_DELIVERY_FAILED"));
    }
}
