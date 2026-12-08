package com.example.hardwarestore.order.event;

/** Published when an unpaid order is cancelled (its stock was given back). */
public record OrderCancelledEvent(String orderCode, Long userId, String reason) {
}
