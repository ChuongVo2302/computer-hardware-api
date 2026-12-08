package com.example.hardwarestore.order.event;

import java.math.BigDecimal;

/** Published when an order's payment succeeded. Only ids and values: listeners run after the transaction ends. */
public record OrderPaidEvent(String orderCode, Long userId, BigDecimal totalAmount) {
}
