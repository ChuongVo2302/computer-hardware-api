package com.example.hardwarestore.product.dto;

import com.example.hardwarestore.brand.dto.BrandResponse;
import com.example.hardwarestore.category.dto.CategoryResponse;
import com.example.hardwarestore.product.Product;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Full product details (product page and admin responses). */
public record ProductResponse(
        Long id,
        String sku,
        String name,
        String slug,
        String description,
        BigDecimal price,
        int stockQuantity,
        CategoryResponse category,
        BrandResponse brand,
        Map<String, Object> specs,
        List<String> imageUrls,
        boolean active,
        Instant createdAt,
        Instant updatedAt
) {
    public static ProductResponse from(Product product) {
        return new ProductResponse(
                product.getId(),
                product.getSku(),
                product.getName(),
                product.getSlug(),
                product.getDescription(),
                product.getPrice(),
                product.getStockQuantity(),
                CategoryResponse.from(product.getCategory()),
                BrandResponse.from(product.getBrand()),
                new LinkedHashMap<>(product.getSpecs()), // not Map.copyOf: specs may contain JSON null values
                List.copyOf(product.getImageUrls()),
                product.isActive(),
                product.getCreatedAt(),
                product.getUpdatedAt()
        );
    }
}
