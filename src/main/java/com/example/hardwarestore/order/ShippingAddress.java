package com.example.hardwarestore.order;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/**
 * Where an order goes. Stored in the orders table itself ({@code @Embeddable}), not in a table of its own:
 * it is a copy taken at checkout and belongs to that one order.
 */
@Embeddable
public record ShippingAddress(
        @Column(name = "recipient_name", nullable = false, length = 100)
        String recipientName,

        @Column(name = "phone", nullable = false, length = 20)
        String phone,

        @Column(name = "address_line", nullable = false, length = 255)
        String addressLine,

        @Column(name = "city", nullable = false, length = 100)
        String city,

        @Column(name = "note", length = 500)
        String note
) {
}
