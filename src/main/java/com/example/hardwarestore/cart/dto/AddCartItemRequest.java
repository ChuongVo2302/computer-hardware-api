package com.example.hardwarestore.cart.dto;

import com.example.hardwarestore.cart.CartService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** Adding a product that is already in the cart increases its quantity. */
public record AddCartItemRequest(
        @NotNull
        Long productId,

        @NotNull @Min(1) @Max(CartService.MAX_QUANTITY_PER_PRODUCT)
        Integer quantity
) {
}
