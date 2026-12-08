package com.example.hardwarestore.cart.dto;

import com.example.hardwarestore.cart.Cart;
import com.example.hardwarestore.cart.CartItem;

import java.math.BigDecimal;
import java.util.List;

/**
 * The whole cart. {@code subtotal} adds up every line, including unavailable ones, so the client
 * can show what the cart would cost; checkout re-checks stock and prices anyway.
 */
public record CartResponse(
        List<CartItemResponse> items,
        int totalQuantity,
        BigDecimal subtotal
) {
    public static CartResponse empty() {
        return new CartResponse(List.of(), 0, BigDecimal.ZERO);
    }

    public static CartResponse from(Cart cart) {
        List<CartItem> items = cart.getItems();
        return new CartResponse(
                items.stream().map(CartItemResponse::from).toList(),
                items.stream().mapToInt(CartItem::getQuantity).sum(),
                items.stream().map(CartItem::getLineTotal).reduce(BigDecimal.ZERO, BigDecimal::add)
        );
    }
}
