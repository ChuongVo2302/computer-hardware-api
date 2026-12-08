package com.example.hardwarestore.payment;

import com.example.hardwarestore.common.exception.ConflictException;
import com.example.hardwarestore.common.exception.ResourceNotFoundException;
import com.example.hardwarestore.order.Order;
import com.example.hardwarestore.order.OrderRepository;
import com.example.hardwarestore.order.OrderService;
import com.example.hardwarestore.order.OrderStatus;
import com.example.hardwarestore.payment.dto.CreatePaymentRequest;
import com.example.hardwarestore.payment.dto.PaymentResponse;
import com.example.hardwarestore.payment.provider.PaymentProvider;
import com.example.hardwarestore.payment.provider.PaymentProvider.ProviderPayment;
import com.example.hardwarestore.payment.provider.PaymentProvider.WebhookEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * Paying for an order:
 * <ol>
 *   <li>The customer starts a payment for an order waiting for payment ({@link #createPayment}).</li>
 *   <li>The provider calls the webhook with the outcome ({@link #handleWebhook}):
 *       success → order PAID; failure → order CANCELLED and its stock given back.</li>
 * </ol>
 * Providers may send the same webhook more than once; a payment that already has its outcome
 * ignores repeats, so the order is never paid or cancelled twice.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentService {

    private final PaymentRepository paymentRepository;
    private final OrderRepository orderRepository;
    private final OrderService orderService;
    private final PaymentProvider paymentProvider;

    /**
     * One payment per order. If the customer lost the checkout link, {@link #getMyPayment} returns it again.
     * <p>
     * The mock provider answers instantly. With a real provider this is a network call, and it would be better
     * made outside the database transaction so a slow provider does not hold a database connection.
     */
    @Transactional
    public PaymentResponse createPayment(Long userId, CreatePaymentRequest request) {
        Order order = orderRepository.findByOrderCodeAndUserId(request.orderCode(), userId)
                .orElseThrow(() -> new ResourceNotFoundException("Order", "code", request.orderCode()));
        if (order.getStatus() != OrderStatus.PENDING_PAYMENT) {
            throw new ConflictException("Only orders waiting for payment can be paid, this order is %s"
                    .formatted(order.getStatus()));
        }
        if (paymentRepository.existsByOrderId(order.getId())) {
            throw new ConflictException("A payment for order %s was already started".formatted(order.getOrderCode()));
        }

        ProviderPayment started = paymentProvider.createPayment(order.getOrderCode(), order.getTotalAmount(),
                request.method());
        Payment payment = new Payment(order, request.method(), started.transactionId(), started.checkoutUrl());
        return PaymentResponse.from(paymentRepository.save(payment));
    }

    @Transactional(readOnly = true)
    public PaymentResponse getMyPayment(Long userId, String orderCode) {
        return paymentRepository.findByOrderOrderCodeAndOrderUserId(orderCode, userId)
                .map(PaymentResponse::from)
                .orElseThrow(() -> new ResourceNotFoundException("Payment", "order code", orderCode));
    }

    /**
     * The provider tells us how a payment went. The payment and the order change in one transaction.
     * If the customer cancels the order at the same moment, {@code @Version} on Order lets only one win;
     * the webhook then fails with 409 and the provider sends it again later.
     */
    @Transactional
    public PaymentResponse handleWebhook(String payload, HttpHeaders headers) {
        WebhookEvent event = paymentProvider.readWebhook(payload, headers);
        Payment payment = paymentRepository.findByProviderTransactionId(event.transactionId())
                .orElseThrow(() -> new ResourceNotFoundException("Payment", "transaction id", event.transactionId()));

        if (payment.getStatus() != PaymentStatus.PENDING) {
            log.info("Webhook for payment {} ignored: it is already {}", event.transactionId(), payment.getStatus());
            return PaymentResponse.from(payment);
        }

        Order order = payment.getOrder();
        boolean orderWaiting = order.getStatus() == OrderStatus.PENDING_PAYMENT;
        if (event.succeeded()) {
            payment.markSucceeded(Instant.now());
            if (orderWaiting) {
                orderService.markPaid(order);
            } else {
                // e.g. the order expired or was cancelled while the customer was still on the payment page
                log.warn("Payment {} succeeded but order {} is {}: the money must be refunded by hand",
                        event.transactionId(), order.getOrderCode(), order.getStatus());
            }
        } else {
            payment.markFailed(event.failureReason());
            if (orderWaiting) {
                orderService.cancelUnpaid(order, "payment failed: " + event.failureReason());
            }
        }
        return PaymentResponse.from(payment);
    }
}
