package com.example.hardwarestore.auth;

import com.example.hardwarestore.auth.dto.AuthResponse;
import com.example.hardwarestore.auth.dto.LoginRequest;
import com.example.hardwarestore.auth.dto.RegisterRequest;
import com.example.hardwarestore.common.exception.ConflictException;
import com.example.hardwarestore.common.exception.UnauthorizedException;
import com.example.hardwarestore.user.Role;
import com.example.hardwarestore.user.User;
import com.example.hardwarestore.user.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;

/**
 * Register, login, refresh and logout.
 * <p>
 * Two kinds of tokens:
 * <ul>
 *   <li><b>Access token</b> (JWT, ~15 min): sent with every request. Not stored; checked by its signature.</li>
 *   <li><b>Refresh token</b> (random string, ~7 days): only used to get a new access token.
 *       Stored (hashed) in the database, so it can be revoked.</li>
 * </ul>
 * Refresh tokens are <b>rotated</b>: each use revokes the old one and returns a new one.
 * If a revoked token is used again, someone may have stolen it, so all of that user's sessions are revoked.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String INVALID_CREDENTIALS = "Invalid email or password";
    private static final String INVALID_REFRESH_TOKEN = "Invalid or expired refresh token";

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final JwtProperties jwtProperties;

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String email = normalizeEmail(request.email());
        if (userRepository.existsByEmail(email)) {
            throw new ConflictException("Email is already registered");
        }
        User user = new User(
                email,
                passwordEncoder.encode(request.password()),
                request.fullName().trim(),
                request.phone(),
                Role.CUSTOMER); // nobody can register as ADMIN
        userRepository.save(user);
        return issueTokens(user);
    }

    @Transactional
    public AuthResponse login(LoginRequest request) {
        // Same message for "unknown email" and "wrong password", so attackers can't find out which emails exist.
        User user = userRepository.findByEmail(normalizeEmail(request.email()))
                .filter(u -> passwordEncoder.matches(request.password(), u.getPasswordHash()))
                .orElseThrow(() -> new UnauthorizedException(INVALID_CREDENTIALS));
        return issueTokens(user);
    }

    /**
     * Swaps a valid refresh token for a new pair of tokens.
     * <p>
     * {@code noRollbackFor}: when a reused token is detected we revoke all sessions and then throw.
     * Without this, the exception would roll back the revocation.
     */
    @Transactional(noRollbackFor = UnauthorizedException.class)
    public AuthResponse refresh(String rawRefreshToken) {
        RefreshToken stored = refreshTokenRepository.findByTokenHash(hash(rawRefreshToken))
                .orElseThrow(() -> new UnauthorizedException(INVALID_REFRESH_TOKEN));

        if (stored.isRevoked()) {
            Long userId = stored.getUser().getId();
            int revoked = refreshTokenRepository.revokeAllActiveByUserId(userId);
            log.warn("Revoked refresh token reused for user {}; revoked {} active session(s)", userId, revoked);
            throw new UnauthorizedException(INVALID_REFRESH_TOKEN);
        }
        if (stored.isExpired(Instant.now())) {
            throw new UnauthorizedException(INVALID_REFRESH_TOKEN);
        }

        stored.revoke();
        return issueTokens(stored.getUser());
    }

    /** Revokes the given refresh token. Unknown or already revoked tokens are ignored (logout is idempotent). */
    @Transactional
    public void logout(String rawRefreshToken) {
        refreshTokenRepository.findByTokenHash(hash(rawRefreshToken))
                .ifPresent(RefreshToken::revoke);
    }

    private AuthResponse issueTokens(User user) {
        String accessToken = jwtService.generateAccessToken(user);

        String rawRefreshToken = generateRandomToken();
        Instant expiresAt = Instant.now().plus(jwtProperties.refreshTokenTtl());
        refreshTokenRepository.save(new RefreshToken(hash(rawRefreshToken), user, expiresAt));

        return AuthResponse.bearer(accessToken, rawRefreshToken, jwtService.getAccessTokenTtl().toSeconds());
    }

    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    /** 256 random bits, URL-safe text. */
    private static String generateRandomToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /**
     * SHA-256, not BCrypt: the token is already long and random, so a fast hash is safe,
     * and a fast hash lets us look the token up directly by its hash.
     */
    static String hash(String rawToken) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e); // every JVM must support it
        }
    }
}
