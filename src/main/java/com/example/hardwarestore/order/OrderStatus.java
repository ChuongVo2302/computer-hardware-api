package com.example.hardwarestore.order;

/**
 * Life cycle of an order:
 * <pre>
 * PENDING_PAYMENT ──> PAID ──> SHIPPING ──> DELIVERED
 *        │
 *        └──────> CANCELLED   (stock is given back)
 * </pre>
 * A paid order cannot be cancelled here: that would need a refund, which is out of scope.
 */
public enum OrderStatus {
    PENDING_PAYMENT,
    PAID,
    SHIPPING,
    DELIVERED,
    CANCELLED;

    public boolean canChangeTo(OrderStatus next) {
        return switch (this) {
            case PENDING_PAYMENT -> next == PAID || next == CANCELLED;
            case PAID -> next == SHIPPING;
            case SHIPPING -> next == DELIVERED;
            case DELIVERED, CANCELLED -> false; // final states
        };
    }
}
