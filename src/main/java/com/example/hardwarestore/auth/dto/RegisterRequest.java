package com.example.hardwarestore.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
        @NotBlank @Email @Size(max = 255)
        String email,

        // BCrypt only uses the first 72 bytes of a password, so longer ones are refused.
        @NotBlank @Size(min = 8, max = 72)
        String password,

        @NotBlank @Size(max = 100)
        String fullName,

        // Optional. Digits and spaces, with an optional leading "+".
        @Pattern(regexp = "^\\+?[0-9 ]{7,20}$", message = "must be a valid phone number")
        String phone
) {
}
