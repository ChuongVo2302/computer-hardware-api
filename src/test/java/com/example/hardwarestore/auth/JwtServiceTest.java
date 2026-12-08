package com.example.hardwarestore.auth;

import com.example.hardwarestore.user.Role;
import com.example.hardwarestore.user.User;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    private static final String SECRET = randomSecret();

    private final JwtService jwtService = new JwtService(properties(SECRET, Duration.ofMinutes(15)));

    @Test
    void generatedTokenCanBeParsedBack() {
        String token = jwtService.generateAccessToken(user(42L, Role.ADMIN));

        AuthenticatedUser parsed = jwtService.parseAccessToken(token);

        assertThat(parsed).isEqualTo(new AuthenticatedUser(42L, "jane@example.com", Role.ADMIN));
    }

    @Test
    void tokenWithChangedPayloadIsRejected() {
        // A customer takes their own valid token and swaps in a payload that says role=ADMIN.
        String[] customerToken = jwtService.generateAccessToken(user(1L, Role.CUSTOMER)).split("\\.");
        String[] adminToken = jwtService.generateAccessToken(user(1L, Role.ADMIN)).split("\\.");
        String tampered = customerToken[0] + "." + adminToken[1] + "." + customerToken[2];

        assertThatThrownBy(() -> jwtService.parseAccessToken(tampered)).isInstanceOf(JwtException.class);
    }

    @Test
    void tokenSignedWithAnotherKeyIsRejected() {
        JwtService otherService = new JwtService(properties(randomSecret(), Duration.ofMinutes(15)));
        String foreignToken = otherService.generateAccessToken(user(1L, Role.ADMIN));

        assertThatThrownBy(() -> jwtService.parseAccessToken(foreignToken)).isInstanceOf(JwtException.class);
    }

    @Test
    void expiredTokenIsRejected() {
        JwtService shortLived = new JwtService(properties(SECRET, Duration.ofSeconds(-1)));
        String expired = shortLived.generateAccessToken(user(1L, Role.CUSTOMER));

        assertThatThrownBy(() -> jwtService.parseAccessToken(expired)).isInstanceOf(ExpiredJwtException.class);
    }

    @Test
    void tooShortSecretFailsAtStartup() {
        String weakSecret = Base64.getEncoder().encodeToString(new byte[16]); // 128 bits

        assertThatThrownBy(() -> new JwtService(properties(weakSecret, Duration.ofMinutes(15))))
                .isInstanceOf(JwtException.class);
    }

    private static User user(Long id, Role role) {
        User user = new User("jane@example.com", "hash", "Jane", null, role);
        ReflectionTestUtils.setField(user, "id", id); // id is normally set by the database
        return user;
    }

    private static JwtProperties properties(String secret, Duration accessTtl) {
        return new JwtProperties(secret, accessTtl, Duration.ofDays(7));
    }

    private static String randomSecret() {
        byte[] bytes = new byte[64];
        new java.security.SecureRandom().nextBytes(bytes);
        return Base64.getEncoder().encodeToString(bytes);
    }
}
