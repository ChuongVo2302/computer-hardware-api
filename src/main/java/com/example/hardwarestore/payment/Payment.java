package com.example.hardwarestore.payment;

import com.example.hardwarestore.common.entity.BaseEntity;
import com.example.hardwarestore.order.Order;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * The payment of one order. Starts as {@link PaymentStatus#PENDING}; the provider's webhook
 * moves it to SUCCEEDED or FAILED through {@link #markSucceeded} / {@link #markFailed}.
 */
@Getter
@Entity
@Table(name = "payments")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Payment extends BaseEntity {

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false, unique = true)
    private Order order;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PaymentMethod method;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PaymentStatus status;

    @Column(name = "provider_transaction_id", nullable = false, unique = true, length = 100)
    private String providerTransactionId;

    @Column(name = "checkout_url", nullable = false, length = 500)
    private String checkoutUrl;

    @Column(name = "failure_reason")
    private String failureReason;

    @Column(name = "paid_at")
    private Instant paidAt;

    @Version
    @Column(nullable = false)
    private Long version;

    /** The amount always comes from the order, never from the client. */
    public Payment(Order order, PaymentMethod method, String providerTransactionId, String checkoutUrl) {
        this.order = order;
        this.method = method;
        this.amount = order.getTotalAmount();
        this.status = PaymentStatus.PENDING;
        this.providerTransactionId = providerTransactionId;
        this.checkoutUrl = checkoutUrl;
    }

    public void markSucceeded(Instant paidAt) {
        requirePending();
        this.status = PaymentStatus.SUCCEEDED;
        this.paidAt = paidAt;
    }

    public void markFailed(String reason) {
        requirePending();
        this.status = PaymentStatus.FAILED;
        this.failureReason = reason;
    }

    private void requirePending() {
        if (status != PaymentStatus.PENDING) {
            throw new IllegalStateException("Payment %s is already %s".formatted(providerTransactionId, status));
        }
    }
}
