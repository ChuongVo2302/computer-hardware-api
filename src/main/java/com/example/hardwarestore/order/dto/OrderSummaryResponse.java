package com.example.hardwarestore.order.dto;

import com.example.hardwarestore.order.Order;
import com.example.hardwarestore.order.OrderStatus;

import java.math.BigDecimal;
import java.time.Instant;

/** One row of an order list; open the order by its code to see the items. */
public record OrderSummaryResponse(
        String orderCode,
        OrderStatus status,
        Long customerId,
        int totalQuantity,
        BigDecimal totalAmount,
        Instant createdAt
) {
    public static OrderSummaryResponse from(Order order) {
        return new OrderSummaryResponse(
                order.getOrderCode(),
                order.getStatus(),
                order.getUser().getId(),
                order.getTotalQuantity(),
                order.getTotalAmount(),
                order.getCreatedAt()
        );
    }
}
