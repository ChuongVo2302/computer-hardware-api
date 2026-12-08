package com.example.hardwarestore.product.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import org.hibernate.validator.constraints.URL;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** Body for creating or updating a product (ADMIN). The slug is generated from the name. */
public record ProductRequest(
        @Schema(example = "ASUS-RTX4070S-DUAL-OC")
        @NotBlank @Size(max = 50)
        String sku,

        @Schema(example = "ASUS Dual GeForce RTX 4070 SUPER OC 12GB")
        @NotBlank @Size(max = 200)
        String name,

        @Size(max = 5000)
        String description,

        @Schema(example = "599.99")
        @NotNull @DecimalMin(value = "0.00", inclusive = false) @Digits(integer = 10, fraction = 2)
        BigDecimal price,

        @NotNull @PositiveOrZero
        Integer stockQuantity,

        @NotNull
        Long categoryId,

        @NotNull
        Long brandId,

        @Schema(description = "Technical specs, any JSON object",
                example = "{\"chipset\": \"GeForce RTX 4070 SUPER\", \"memoryGB\": 12}")
        @Size(max = 50)
        Map<String, Object> specs,

        @Size(max = 10)
        List<@NotBlank @URL @Size(max = 500) String> imageUrls
) {
}
