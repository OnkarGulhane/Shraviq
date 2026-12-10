package com.callos.platform.billing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.callos.platform.api.v1.error.ApiException;
import com.callos.platform.billing.PaymentProviderPort.CreateOrderRequest;
import com.callos.platform.config.BillingProperties;
import com.callos.platform.organization.InvitationRepository;
import com.callos.platform.organization.MembershipRepository;
import com.callos.platform.organization.OrganizationRepository;
import com.callos.platform.recordings.RecordingRepository;
import com.callos.platform.transcription.TranscriptionJobRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;

class BillingAdaptersAndEntitlementsTest {

    @Configuration
    @EnableConfigurationProperties(BillingProperties.class)
    static class BaseConfig {
        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper();
        }
    }

    private final ApplicationContextRunner adapterRunner = new ApplicationContextRunner()
            .withUserConfiguration(
                    BaseConfig.class,
                    MockPaymentProviderAdapter.class,
                    RazorpayPaymentProviderAdapter.class);

    @Test
    void selectsPaymentAdapterAndRequiresRazorpayCredentials() {
        adapterRunner.run(ctx -> {
            assertThat(ctx).hasSingleBean(MockPaymentProviderAdapter.class);
            assertThat(ctx).hasSingleBean(PaymentProviderPort.class);
        });

        adapterRunner
                .withPropertyValues(
                        "app.billing.provider=razorpay",
                        "app.billing.razorpay-key-id=rzp_test_123",
                        "app.billing.razorpay-key-secret=rzp_sec_456")
                .run(ctx -> assertThat(ctx).hasSingleBean(RazorpayPaymentProviderAdapter.class));

        adapterRunner
                .withPropertyValues("app.billing.provider=razorpay")
                .run(ctx -> assertThat(ctx).hasFailed());
    }

    @Test
    @SuppressWarnings("unchecked")
    void razorpayAdapterCreatesOrderWithBasicAuthAndVerifiesHmacSignature() throws Exception {
        HttpClient client = mock(HttpClient.class);
        HttpResponse<String> okRes = mock(HttpResponse.class);
        when(okRes.statusCode()).thenReturn(200);
        when(okRes.body()).thenReturn("{\"id\":\"order_rzp_001\"}");
        when(client.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(okRes);

        BillingProperties props = new BillingProperties(
                "razorpay",
                "rzp_test_id",
                "rzp_test_secret",
                "whsec_rzp_live",
                "https://api.razorpay.com/v1",
                "Seller",
                "27AABCS1429B1ZS",
                "Maharashtra",
                14,
                7,
                1800,
                300);

        RazorpayPaymentProviderAdapter adapter =
                new RazorpayPaymentProviderAdapter(props, new ObjectMapper(), client);

        PaymentProviderPort.CreateOrderResult result = adapter.createOrder(new CreateOrderRequest(
                UUID.randomUUID(), UUID.randomUUID(), 58882L, "INR", "rec_1", Map.of()));
        assertThat(result.providerOrderId()).isEqualTo("order_rzp_001");
        assertThat(result.checkoutMode()).isEqualTo("RAZORPAY_CHECKOUT");

        ArgumentCaptor<HttpRequest> reqCaptor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(client).send(reqCaptor.capture(), any());
        assertThat(reqCaptor.getValue().headers().firstValue("Authorization"))
                .hasValueSatisfying(v -> assertThat(v).startsWith("Basic "));

        String payload = "{\"event\":\"payment.captured\"}";
        String validSig = MockPaymentProviderAdapter.signPayloadHex("whsec_rzp_live", payload);
        assertThat(adapter.verifyWebhookSignature(payload, validSig)).isTrue();
        assertThat(adapter.verifyWebhookSignature(payload, "tampered")).isFalse();
    }

    @Test
    void enforcesSeatsStorageTranscriptionQuotasAnd7DayGracePeriod() {
        OrganizationSubscriptionRepository subRepo = mock(OrganizationSubscriptionRepository.class);
        BillingPlanRepository planRepo = mock(BillingPlanRepository.class);
        OrganizationRepository orgRepo = mock(OrganizationRepository.class);
        MembershipRepository memRepo = mock(MembershipRepository.class);
        InvitationRepository invRepo = mock(InvitationRepository.class);
        RecordingRepository recRepo = mock(RecordingRepository.class);
        TranscriptionJobRepository txJobRepo = mock(TranscriptionJobRepository.class);

        BillingEntitlementService service = new BillingEntitlementService(
                subRepo, planRepo, orgRepo, memRepo, invRepo, recRepo, txJobRepo, BillingProperties.defaults());

        UUID orgId = UUID.randomUUID();
        Instant now = Instant.now();
        OrganizationSubscriptionEntity sub = new OrganizationSubscriptionEntity(
                UUID.randomUUID(), orgId, "STARTER", BillingCycle.MONTHLY, SubscriptionStatus.ACTIVE,
                3, 10_000L, 5_000L, 300, 0,
                now.minus(5, ChronoUnit.DAYS), now.plus(25, ChronoUnit.DAYS), now, now);
        when(subRepo.findByOrganizationId(orgId)).thenReturn(Optional.of(sub));

        // Seat limit reached (2 active + 1 pending = 3 / 3)
        when(memRepo.countByOrganizationIdAndStatus(orgId, "ACTIVE")).thenReturn(2L);
        when(invRepo.countByOrganizationIdAndStatus(orgId, "PENDING")).thenReturn(1L);
        assertThatThrownBy(() -> service.assertSeatAvailable(orgId))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.PAYMENT_REQUIRED);
                    assertThat(((ApiException) ex).getCode()).isEqualTo("SEAT_LIMIT_EXCEEDED");
                });

        // Storage limit reached
        when(recRepo.sumAllocatedBytesByOrganization(orgId)).thenReturn(14_500L);
        assertThatThrownBy(() -> service.assertStorageAvailable(orgId, 1_000L))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode()).isEqualTo("STORAGE_ENTITLEMENT_EXCEEDED"));

        // Monthly transcription quota exceeded
        when(txJobRepo.sumConsumedSecondsSince(orgId, sub.getCurrentPeriodStart())).thenReturn(300L * 60L);
        assertThatThrownBy(() -> service.assertTranscriptionMinutesAvailable(orgId, 60))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode()).isEqualTo("TRANSCRIPTION_QUOTA_EXCEEDED"));

        // Grace period active -> permits within 7 days, blocks once expired
        sub.setStatus(SubscriptionStatus.PAST_DUE);
        sub.setGraceUntil(now.plus(3, ChronoUnit.DAYS));
        when(memRepo.countByOrganizationIdAndStatus(orgId, "ACTIVE")).thenReturn(1L);
        when(invRepo.countByOrganizationIdAndStatus(orgId, "PENDING")).thenReturn(0L);
        service.assertSeatAvailable(orgId);

        sub.setGraceUntil(now.minus(1, ChronoUnit.HOURS));
        assertThatThrownBy(() -> service.assertSeatAvailable(orgId))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode()).isEqualTo("GRACE_PERIOD_EXPIRED"));
    }
}
