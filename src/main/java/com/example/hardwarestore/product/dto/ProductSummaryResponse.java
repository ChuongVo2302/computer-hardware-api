package com.example.hardwarestore.product.dto;

import com.example.hardwarestore.product.Product;

import java.math.BigDecimal;

/** One row of the product list: just enough for a product card, without specs or description. */
public record ProductSummaryResponse(
        Long id,
        String sku,
        String name,
        String slug,
        BigDecimal price,
        int stockQuantity,
        String categorySlug,
        String brandName,
        String thumbnailUrl
) {
    public static ProductSummaryResponse from(Product product) {
        return new ProductSummaryResponse(
                product.getId(),
                product.getSku(),
                product.getName(),
                product.getSlug(),
                product.getPrice(),
                product.getStockQuantity(),
                product.getCategory().getSlug(),
                product.getBrand().getName(),
                product.getImageUrls().isEmpty() ? null : product.getImageUrls().getFirst()
        );
    }
}
