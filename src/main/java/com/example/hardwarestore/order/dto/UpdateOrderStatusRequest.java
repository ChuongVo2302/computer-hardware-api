package com.example.hardwarestore.order.dto;

import com.example.hardwarestore.order.OrderStatus;
import jakarta.validation.constraints.NotNull;

/** Body of PATCH /admin/orders/{code}/status. An unknown status name is rejected with 400 by JSON parsing. */
public record UpdateOrderStatusRequest(
        @NotNull
        OrderStatus status
) {
}
