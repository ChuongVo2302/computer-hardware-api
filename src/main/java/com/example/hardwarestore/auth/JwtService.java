package com.example.hardwarestore.auth;

import com.example.hardwarestore.user.Role;
import com.example.hardwarestore.user.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;

/**
 * Creates and checks access tokens (JWT signed with HMAC-SHA).
 * <p>
 * Token content: {@code sub} = user id, plus {@code email} and {@code role} claims.
 * Anyone can read a JWT (it is only Base64), so it must never contain secrets.
 * The signature only proves that we created it and that nobody changed it.
 */
@Service
public class JwtService {

    private static final String EMAIL_CLAIM = "email";
    private static final String ROLE_CLAIM = "role";

    private final SecretKey key;
    private final Duration accessTokenTtl;

    public JwtService(JwtProperties properties) {
        // Fails at startup if the key is shorter than 256 bits, so a weak key never reaches production.
        this.key = Keys.hmacShaKeyFor(Decoders.BASE64.decode(properties.secret()));
        this.accessTokenTtl = properties.accessTokenTtl();
    }

    public String generateAccessToken(User user) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(user.getId().toString())
                .claim(EMAIL_CLAIM, user.getEmail())
                .claim(ROLE_CLAIM, user.getRole().name())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(accessTokenTtl)))
                .signWith(key)
                .compact();
    }

    /**
     * Checks the signature and expiry, then reads the user from the token.
     *
     * @throws JwtException if the token is invalid, expired or was changed
     */
    public AuthenticatedUser parseAccessToken(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(key)
                .build()
                .parseSignedClaims(token)
                .getPayload();
        try {
            return new AuthenticatedUser(
                    Long.valueOf(claims.getSubject()),
                    claims.get(EMAIL_CLAIM, String.class),
                    Role.valueOf(claims.get(ROLE_CLAIM, String.class)));
        } catch (IllegalArgumentException | NullPointerException e) {
            // Signed by us but with unexpected content: treat it like any other bad token.
            throw new JwtException("Token has invalid claims", e);
        }
    }

    public Duration getAccessTokenTtl() {
        return accessTokenTtl;
    }
}
