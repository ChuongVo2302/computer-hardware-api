package com.example.hardwarestore.payment.provider;

import com.example.hardwarestore.common.exception.BadRequestException;
import com.example.hardwarestore.common.exception.UnauthorizedException;
import com.example.hardwarestore.payment.PaymentMethod;
import com.example.hardwarestore.payment.provider.PaymentProvider.WebhookEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MockPaymentProviderTest {

    private final MockPaymentProvider provider = new MockPaymentProvider(
            new MockPaymentProperties("s3cret", "https://pay.mock.local/checkout"), JsonMapper.builder().build());

    @Test
    void createPayment_returnsNewTransactionAndCheckoutUrl() {
        PaymentProvider.ProviderPayment first = provider.createPayment("HS-1", new BigDecimal("10.00"), PaymentMethod.CARD);
        PaymentProvider.ProviderPayment second = provider.createPayment("HS-1", new BigDecimal("10.00"), PaymentMethod.CARD);

        assertThat(first.transactionId()).startsWith("MOCK-").isNotEqualTo(second.transactionId());
        assertThat(first.checkoutUrl()).isEqualTo("https://pay.mock.local/checkout/" + first.transactionId());
    }

    @Test
    void readWebhook_success() {
        WebhookEvent event = provider.readWebhook("{\"transactionId\": \"MOCK-1\", \"status\": \"SUCCEEDED\"}",
                secret("s3cret"));

        assertThat(event).isEqualTo(new WebhookEvent("MOCK-1", true, null));
    }

    @Test
    void readWebhook_failureWithoutReason_getsDefaultReason() {
        WebhookEvent event = provider.readWebhook("{\"transactionId\": \"MOCK-1\", \"status\": \"FAILED\"}",
                secret("s3cret"));

        assertThat(event).isEqualTo(new WebhookEvent("MOCK-1", false, "Payment failed"));
    }

    @Test
    void readWebhook_wrongOrMissingSecret_throwsUnauthorized() {
        String body = "{\"transactionId\": \"MOCK-1\", \"status\": \"SUCCEEDED\"}";

        assertThatThrownBy(() -> provider.readWebhook(body, secret("guess"))).isInstanceOf(UnauthorizedException.class);
        assertThatThrownBy(() -> provider.readWebhook(body, new HttpHeaders())).isInstanceOf(UnauthorizedException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "not json",
            "null",
            "{\"status\": \"SUCCEEDED\"}",
            "{\"transactionId\": \"MOCK-1\", \"status\": \"PAID\"}",
            "{\"transactionId\": \"MOCK-1\"}",
    })
    void readWebhook_badBody_throwsBadRequest(String body) {
        assertThatThrownBy(() -> provider.readWebhook(body, secret("s3cret"))).isInstanceOf(BadRequestException.class);
    }

    private static HttpHeaders secret(String value) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(MockPaymentProvider.SECRET_HEADER, value);
        return headers;
    }
}
