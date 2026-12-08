package com.example.hardwarestore.product.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/** Sets the stock to an exact number (e.g. after counting the warehouse). */
public record UpdateStockRequest(
        @NotNull @PositiveOrZero
        Integer stockQuantity
) {
}
