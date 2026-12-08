package com.example.hardwarestore.auth.dto;

/**
 * Returned by register, login and refresh.
 *
 * @param accessToken  send as {@code Authorization: Bearer <accessToken>} on every request
 * @param refreshToken keep it safe; use it with POST /auth/refresh when the access token expires
 * @param expiresIn    access token lifetime in seconds
 */
public record AuthResponse(
        String accessToken,
        String refreshToken,
        String tokenType,
        long expiresIn
) {
    public static AuthResponse bearer(String accessToken, String refreshToken, long expiresIn) {
        return new AuthResponse(accessToken, refreshToken, "Bearer", expiresIn);
    }
}
