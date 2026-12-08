package com.example.hardwarestore.order.event;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Tells the customer about their order. For now a "mock email" written to the log.
 * <p>
 * {@code @TransactionalEventListener} (AFTER_COMMIT by default) runs only once the change is really saved:
 * if the transaction rolls back, no email says "your order is paid". It runs after the commit, so an error
 * here cannot undo the payment either. A real email service would be called from here, or the event
 * handed to a message queue so that failed emails can be retried.
 */
@Slf4j
@Component
public class OrderNotificationListener {

    @TransactionalEventListener
    public void onOrderPaid(OrderPaidEvent event) {
        log.info("[mock email] to user {}: payment of {} received, order {} is being prepared",
                event.userId(), event.totalAmount(), event.orderCode());
    }

    @TransactionalEventListener
    public void onOrderCancelled(OrderCancelledEvent event) {
        log.info("[mock email] to user {}: order {} was cancelled ({})",
                event.userId(), event.orderCode(), event.reason());
    }
}
