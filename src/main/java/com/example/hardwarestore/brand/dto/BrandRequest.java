package com.example.hardwarestore.brand.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Body for creating or updating a brand. The slug is generated from the name. */
public record BrandRequest(
        @NotBlank @Size(max = 50)
        String name
) {
}
