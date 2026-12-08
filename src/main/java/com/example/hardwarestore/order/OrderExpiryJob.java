package com.example.hardwarestore.order;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;

/**
 * Cancels orders that were not paid within {@code app.orders.payment-timeout}, giving their stock back.
 * Without it, a customer who checks out and walks away would keep those units out of the shop for good.
 */
@Slf4j
@Component
public class OrderExpiryJob {

    private final OrderService orderService;
    private final Duration paymentTimeout;

    public OrderExpiryJob(OrderService orderService,
                          @Value("${app.orders.payment-timeout}") Duration paymentTimeout) {
        this.orderService = orderService;
        this.paymentTimeout = paymentTimeout;
    }

    @Scheduled(fixedDelayString = "${app.orders.expiry-check-interval}")
    public void cancelExpiredOrders() {
        try {
            int cancelled = orderService.cancelExpiredOrders(Instant.now().minus(paymentTimeout));
            if (cancelled > 0) {
                log.info("Cancelled {} order(s) not paid within {}", cancelled, paymentTimeout);
            }
        } catch (RuntimeException e) {
            // e.g. a payment arrived for one of the orders at the same moment: the next run tries again
            log.warn("Cancelling expired orders failed, will retry: {}", e.getMessage());
        }
    }
}
