package com.example.hardwarestore.payment.dto;

import com.example.hardwarestore.payment.PaymentMethod;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** Body of POST /payments. No amount: it is always taken from the order. */
public record CreatePaymentRequest(
        @NotBlank
        String orderCode,

        @NotNull
        PaymentMethod method
) {
}
