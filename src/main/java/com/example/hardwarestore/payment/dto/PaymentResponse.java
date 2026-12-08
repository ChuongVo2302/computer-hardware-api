package com.example.hardwarestore.payment.dto;

import com.example.hardwarestore.payment.Payment;
import com.example.hardwarestore.payment.PaymentMethod;
import com.example.hardwarestore.payment.PaymentStatus;

import java.math.BigDecimal;
import java.time.Instant;

/** A payment as the customer sees it. While PENDING, the customer pays at {@code checkoutUrl}. */
public record PaymentResponse(
        String orderCode,
        PaymentStatus status,
        PaymentMethod method,
        BigDecimal amount,
        String transactionId,
        String checkoutUrl,
        String failureReason,
        Instant paidAt,
        Instant createdAt
) {
    public static PaymentResponse from(Payment payment) {
        return new PaymentResponse(
                payment.getOrder().getOrderCode(),
                payment.getStatus(),
                payment.getMethod(),
                payment.getAmount(),
                payment.getProviderTransactionId(),
                payment.getCheckoutUrl(),
                payment.getFailureReason(),
                payment.getPaidAt(),
                payment.getCreatedAt()
        );
    }
}
