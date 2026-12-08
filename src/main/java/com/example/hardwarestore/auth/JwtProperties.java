package com.example.hardwarestore.auth;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Settings under {@code app.jwt} in application.yml.
 *
 * @param secret          Base64-encoded HMAC key for signing access tokens
 * @param accessTokenTtl  how long an access token is valid (short, e.g. 15m)
 * @param refreshTokenTtl how long a refresh token is valid (long, e.g. 7d)
 */
@ConfigurationProperties(prefix = "app.jwt")
public record JwtProperties(String secret, Duration accessTokenTtl, Duration refreshTokenTtl) {
}
