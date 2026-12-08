package com.example.hardwarestore.payment;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    boolean existsByOrderId(Long orderId);

    /** Only finds the payment if its order belongs to this user. */
    Optional<Payment> findByOrderOrderCodeAndOrderUserId(String orderCode, Long userId);

    Optional<Payment> findByProviderTransactionId(String providerTransactionId);
}
