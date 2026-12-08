package com.example.hardwarestore.payment.provider;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings under {@code app.payment.mock} in application.yml.
 *
 * @param webhookSecret   the value the webhook caller must send in the {@code X-Webhook-Secret} header
 * @param checkoutBaseUrl base of the (pretend) payment page the customer is sent to
 */
@ConfigurationProperties(prefix = "app.payment.mock")
public record MockPaymentProperties(String webhookSecret, String checkoutBaseUrl) {
}
