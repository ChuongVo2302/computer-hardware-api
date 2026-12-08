package com.example.hardwarestore.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Body of PUT /users/me. Email and role cannot be changed here. */
public record UpdateProfileRequest(
        @NotBlank @Size(max = 100)
        String fullName,

        // Optional. Digits and spaces, with an optional leading "+".
        @Pattern(regexp = "^\\+?[0-9 ]{7,20}$", message = "must be a valid phone number")
        String phone
) {
}
