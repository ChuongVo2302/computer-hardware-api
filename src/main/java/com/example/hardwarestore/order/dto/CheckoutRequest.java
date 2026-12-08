package com.example.hardwarestore.order.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Body of POST /orders/checkout. The items come from the cart, so only the shipping details are sent. */
public record CheckoutRequest(
        @NotBlank @Size(max = 100)
        String recipientName,

        // Same rule as the profile phone, but required: the courier needs it.
        @NotBlank
        @Pattern(regexp = "^\\+?[0-9 ]{7,20}$", message = "must be a valid phone number")
        String phone,

        @NotBlank @Size(max = 255)
        String addressLine,

        @NotBlank @Size(max = 100)
        String city,

        // Optional, e.g. "call before delivery".
        @Size(max = 500)
        String note
) {
}
