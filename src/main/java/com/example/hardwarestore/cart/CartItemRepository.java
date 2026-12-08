package com.example.hardwarestore.cart;

import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Used only to insert new items right away, so their generated id can be returned in the same response.
 * Updates and deletes go through {@link Cart}.
 */
public interface CartItemRepository extends JpaRepository<CartItem, Long> {
}
