package com.example.hardwarestore.payment.provider;

import com.example.hardwarestore.payment.PaymentMethod;
import org.springframework.http.HttpHeaders;

import java.math.BigDecimal;

/**
 * The outside payment service (Stripe, a bank gateway, ...). The rest of the app only talks to this interface,
 * so swapping {@link MockPaymentProvider} for a real provider does not touch the payment or order logic.
 * <p>
 * The flow every provider follows: we start a payment and send the customer to the provider's page;
 * later the provider calls our webhook to say whether the money arrived.
 */
public interface PaymentProvider {

    /** Starts a payment at the provider. The customer then pays at the returned checkout URL. */
    ProviderPayment createPayment(String orderCode, BigDecimal amount, PaymentMethod method);

    /**
     * Checks that a webhook call really comes from the provider and reads it.
     * Gets the raw body, not parsed JSON: real providers sign the exact bytes they sent.
     *
     * @throws com.example.hardwarestore.common.exception.UnauthorizedException if the call is not from the provider
     * @throws com.example.hardwarestore.common.exception.BadRequestException   if the body cannot be read
     */
    WebhookEvent readWebhook(String payload, HttpHeaders headers);

    /** What the provider gives back for a new payment. */
    record ProviderPayment(String transactionId, String checkoutUrl) {
    }

    /** What a webhook says: the payment with this transaction id succeeded, or failed and why. */
    record WebhookEvent(String transactionId, boolean succeeded, String failureReason) {
    }
}
