package com.example.hardwarestore.payment.provider;

import com.example.hardwarestore.common.exception.BadRequestException;
import com.example.hardwarestore.common.exception.UnauthorizedException;
import com.example.hardwarestore.payment.PaymentMethod;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;

/**
 * A pretend payment provider for development and tests: no money moves.
 * <p>
 * Creating a payment just makes up a transaction id. The payment's outcome is then sent by hand
 * (Swagger, curl or a test) to {@code POST /api/v1/payments/webhook}, playing the provider's part:
 * <pre>
 * X-Webhook-Secret: &lt;app.payment.mock.webhook-secret&gt;
 * {"transactionId": "MOCK-...", "status": "SUCCEEDED"}
 * {"transactionId": "MOCK-...", "status": "FAILED", "failureReason": "Card declined"}
 * </pre>
 * A shared secret is enough for a mock. Real providers sign each webhook body instead (e.g. Stripe's
 * HMAC signature header), which {@link PaymentProvider#readWebhook} is designed for.
 * <p>
 * Active unless {@code app.payment.provider} names another provider.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "app.payment.provider", havingValue = "mock", matchIfMissing = true)
@EnableConfigurationProperties(MockPaymentProperties.class)
@RequiredArgsConstructor
public class MockPaymentProvider implements PaymentProvider {

    static final String SECRET_HEADER = "X-Webhook-Secret";

    private final MockPaymentProperties properties;
    private final JsonMapper jsonMapper;

    @Override
    public ProviderPayment createPayment(String orderCode, BigDecimal amount, PaymentMethod method) {
        String transactionId = "MOCK-" + UUID.randomUUID();
        log.info("Mock payment {} started for order {}: {} by {}", transactionId, orderCode, amount, method);
        return new ProviderPayment(transactionId, properties.checkoutBaseUrl() + "/" + transactionId);
    }

    @Override
    public WebhookEvent readWebhook(String payload, HttpHeaders headers) {
        if (!isValidSecret(headers.getFirst(SECRET_HEADER))) {
            throw new UnauthorizedException("Invalid webhook secret");
        }
        MockWebhook webhook = parse(payload);
        if (webhook == null || webhook.transactionId() == null || webhook.transactionId().isBlank()) {
            throw new BadRequestException("Webhook transactionId is required");
        }
        return switch (webhook.status()) {
            case "SUCCEEDED" -> new WebhookEvent(webhook.transactionId(), true, null);
            case "FAILED" -> new WebhookEvent(webhook.transactionId(), false,
                    webhook.failureReason() == null || webhook.failureReason().isBlank()
                            ? "Payment failed" : webhook.failureReason().trim());
            case null, default -> throw new BadRequestException("Webhook status must be SUCCEEDED or FAILED");
        };
    }

    /** Constant-time comparison, so the secret cannot be guessed one character at a time from response times. */
    private boolean isValidSecret(String received) {
        return received != null && MessageDigest.isEqual(
                received.getBytes(StandardCharsets.UTF_8),
                properties.webhookSecret().getBytes(StandardCharsets.UTF_8));
    }

    private MockWebhook parse(String payload) {
        try {
            return jsonMapper.readValue(payload, MockWebhook.class);
        } catch (JacksonException | IllegalArgumentException e) {
            throw new BadRequestException("Malformed webhook body");
        }
    }

    /** The JSON the mock "provider" sends. */
    record MockWebhook(String transactionId, String status, String failureReason) {
    }
}
