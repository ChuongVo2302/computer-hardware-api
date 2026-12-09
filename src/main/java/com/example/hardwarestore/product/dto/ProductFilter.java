package com.example.hardwarestore.product.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/** Query parameters of GET /products. Every filter is optional; filters are combined with AND. */
public record ProductFilter(
        @Schema(description = "Category slug", example = "gpu")
        String category,

        @Schema(description = "Brand slug", example = "asus")
        String brand,

        @PositiveOrZero
        BigDecimal minPrice,

        @PositiveOrZero
        BigDecimal maxPrice,

        @Schema(description = "Words to search in the product name or SKU, in any order (split on spaces and hyphens)",
                example = "rtx 4070")
        @Size(max = 100)
        String q
) {
}
