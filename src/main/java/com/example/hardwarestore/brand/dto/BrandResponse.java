package com.example.hardwarestore.brand.dto;

import com.example.hardwarestore.brand.Brand;

public record BrandResponse(
        Long id,
        String name,
        String slug
) {
    public static BrandResponse from(Brand brand) {
        return new BrandResponse(brand.getId(), brand.getName(), brand.getSlug());
    }
}
