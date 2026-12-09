package com.example.hardwarestore.cart.dto;

import com.example.hardwarestore.cart.CartItem;
import com.example.hardwarestore.product.Product;

import java.math.BigDecimal;

/**
 * One cart line with the product's current price.
 * {@code available = false} means this line cannot be bought right now: the product was removed from the catalog
 * or there is less stock than {@code quantity}.
 */
public record CartItemResponse(
        Long id,
        Long productId,
        String sku,
        String name,
        String slug,
        String thumbnailUrl,
        BigDecimal unitPrice,
        int quantity,
        BigDecimal lineTotal,
        int stockQuantity,
        boolean available
) {
    public static CartItemResponse from(CartItem item) {
        Product product = item.getProduct();
        return new CartItemResponse(
                item.getId(),
                product.getId(),
                product.getSku(),
                product.getName(),
                product.getSlug(),
                product.getImageUrls().isEmpty() ? null : product.getImageUrls().getFirst(),
                product.getPrice(),
                item.getQuantity(),
                item.getLineTotal(),
                product.getStockQuantity(),
                item.isAvailable()
        );
    }
}
