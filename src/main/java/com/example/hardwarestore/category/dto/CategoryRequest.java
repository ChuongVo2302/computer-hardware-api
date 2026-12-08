package com.example.hardwarestore.category.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Body for creating or updating a category. The slug is generated from the name. */
public record CategoryRequest(
        @NotBlank @Size(max = 50)
        String name,

        @Size(max = 500)
        String description
) {
}
