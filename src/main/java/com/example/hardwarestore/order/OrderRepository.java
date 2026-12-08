package com.example.hardwarestore.order;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * The paged queries do not fetch items with an entity graph: fetching a collection together with LIMIT/OFFSET
 * makes Hibernate page in memory. Items of a page are loaded in one batch query instead
 * ({@code default_batch_fetch_size}).
 */
public interface OrderRepository extends JpaRepository<Order, Long> {

    @EntityGraph(attributePaths = {"items", "items.product"})
    Optional<Order> findByOrderCode(String orderCode);

    /** Only finds the order if it belongs to this user, so customers can't open each other's orders. */
    @EntityGraph(attributePaths = {"items", "items.product"})
    Optional<Order> findByOrderCodeAndUserId(String orderCode, Long userId);

    Page<Order> findByUserId(Long userId, Pageable pageable);

    Page<Order> findByStatus(OrderStatus status, Pageable pageable);

    /** For the payment timeout: unpaid orders placed before a point in time. Items are loaded in batches. */
    List<Order> findByStatusAndCreatedAtBefore(OrderStatus status, Instant createdBefore);
}
