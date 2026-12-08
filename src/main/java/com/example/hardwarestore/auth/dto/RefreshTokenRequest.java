package com.example.hardwarestore.auth.dto;

import jakarta.validation.constraints.NotBlank;

/** Body of POST /auth/refresh and POST /auth/logout. */
public record RefreshTokenRequest(@NotBlank String refreshToken) {
}
