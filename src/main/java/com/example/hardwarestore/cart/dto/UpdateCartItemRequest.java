package com.example.hardwarestore.cart.dto;

import com.example.hardwarestore.cart.CartService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** Sets the exact quantity of a cart item. To remove an item, use DELETE instead of quantity 0. */
public record UpdateCartItemRequest(
        @NotNull @Min(1) @Max(CartService.MAX_QUANTITY_PER_PRODUCT)
        Integer quantity
) {
}
