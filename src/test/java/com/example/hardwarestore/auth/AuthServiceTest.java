package com.example.hardwarestore.auth;

import com.example.hardwarestore.auth.dto.AuthResponse;
import com.example.hardwarestore.auth.dto.LoginRequest;
import com.example.hardwarestore.auth.dto.RegisterRequest;
import com.example.hardwarestore.common.exception.ConflictException;
import com.example.hardwarestore.common.exception.UnauthorizedException;
import com.example.hardwarestore.user.Role;
import com.example.hardwarestore.user.User;
import com.example.hardwarestore.user.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    private static final Duration REFRESH_TTL = Duration.ofDays(7);

    @Mock
    private UserRepository userRepository;
    @Mock
    private RefreshTokenRepository refreshTokenRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private JwtService jwtService;

    private AuthService authService;

    @BeforeEach
    void setUp() {
        JwtProperties properties = new JwtProperties("unused", Duration.ofMinutes(15), REFRESH_TTL);
        authService = new AuthService(userRepository, refreshTokenRepository, passwordEncoder, jwtService, properties);
    }

    // ---------- register ----------

    @Test
    void register_createsCustomerWithHashedPasswordAndReturnsTokens() {
        stubTokenCreation();
        when(userRepository.existsByEmail("jane@example.com")).thenReturn(false);
        when(passwordEncoder.encode("secret123")).thenReturn("hashed");

        AuthResponse response = authService.register(
                new RegisterRequest("  Jane@Example.COM ", "secret123", " Jane Doe ", null));

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(saved.capture());
        assertThat(saved.getValue().getEmail()).isEqualTo("jane@example.com");
        assertThat(saved.getValue().getPasswordHash()).isEqualTo("hashed");
        assertThat(saved.getValue().getFullName()).isEqualTo("Jane Doe");
        assertThat(saved.getValue().getRole()).isEqualTo(Role.CUSTOMER);

        assertThat(response.accessToken()).isEqualTo("access-token");
        assertThat(response.refreshToken()).isNotBlank();
        assertThat(response.tokenType()).isEqualTo("Bearer");
        assertThat(response.expiresIn()).isEqualTo(900);
    }

    @Test
    void register_duplicateEmail_throwsConflict() {
        when(userRepository.existsByEmail("jane@example.com")).thenReturn(true);

        assertThatThrownBy(() -> authService.register(
                new RegisterRequest("Jane@example.com", "secret123", "Jane", null)))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Email is already registered");
        verify(userRepository, never()).save(any());
    }

    // ---------- login ----------

    @Test
    void login_correctPassword_returnsTokens() {
        stubTokenCreation();
        User user = user(1L);
        when(userRepository.findByEmail("jane@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("secret123", "hashed")).thenReturn(true);

        AuthResponse response = authService.login(new LoginRequest("JANE@example.com", "secret123"));

        assertThat(response.accessToken()).isEqualTo("access-token");
        verify(refreshTokenRepository).save(any(RefreshToken.class));
    }

    @Test
    void login_wrongPassword_throwsUnauthorized() {
        when(userRepository.findByEmail("jane@example.com")).thenReturn(Optional.of(user(1L)));
        when(passwordEncoder.matches("wrong", "hashed")).thenReturn(false);

        assertThatThrownBy(() -> authService.login(new LoginRequest("jane@example.com", "wrong")))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage("Invalid email or password");
    }

    @Test
    void login_unknownEmail_throwsSameErrorAsWrongPassword() {
        when(userRepository.findByEmail("nobody@example.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.login(new LoginRequest("nobody@example.com", "secret123")))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage("Invalid email or password");
    }

    // ---------- refresh ----------

    @Test
    void refresh_validToken_revokesOldTokenAndIssuesNewOne() {
        stubTokenCreation();
        RefreshToken stored = new RefreshToken(AuthService.hash("old-token"), user(1L), Instant.now().plusSeconds(60));
        when(refreshTokenRepository.findByTokenHash(AuthService.hash("old-token"))).thenReturn(Optional.of(stored));

        AuthResponse response = authService.refresh("old-token");

        assertThat(stored.isRevoked()).isTrue();
        assertThat(response.refreshToken()).isNotEqualTo("old-token");
        ArgumentCaptor<RefreshToken> saved = ArgumentCaptor.forClass(RefreshToken.class);
        verify(refreshTokenRepository).save(saved.capture());
        assertThat(saved.getValue().getTokenHash()).isEqualTo(AuthService.hash(response.refreshToken()));
        assertThat(saved.getValue().isRevoked()).isFalse();
    }

    @Test
    void refresh_reusedRevokedToken_revokesAllSessionsOfThatUser() {
        RefreshToken stored = new RefreshToken(AuthService.hash("stolen"), user(7L), Instant.now().plusSeconds(60));
        stored.revoke();
        when(refreshTokenRepository.findByTokenHash(AuthService.hash("stolen"))).thenReturn(Optional.of(stored));

        assertThatThrownBy(() -> authService.refresh("stolen")).isInstanceOf(UnauthorizedException.class);
        verify(refreshTokenRepository).revokeAllActiveByUserId(7L);
        verify(refreshTokenRepository, never()).save(any());
    }

    @Test
    void refresh_expiredToken_throwsUnauthorized() {
        RefreshToken stored = new RefreshToken(AuthService.hash("old"), user(1L), Instant.now().minusSeconds(1));
        when(refreshTokenRepository.findByTokenHash(AuthService.hash("old"))).thenReturn(Optional.of(stored));

        assertThatThrownBy(() -> authService.refresh("old")).isInstanceOf(UnauthorizedException.class);
        verify(refreshTokenRepository, never()).save(any());
    }

    @Test
    void refresh_unknownToken_throwsUnauthorized() {
        when(refreshTokenRepository.findByTokenHash(any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.refresh("made-up")).isInstanceOf(UnauthorizedException.class);
    }

    // ---------- logout ----------

    @Test
    void logout_revokesTheToken() {
        RefreshToken stored = new RefreshToken(AuthService.hash("token"), user(1L), Instant.now().plusSeconds(60));
        when(refreshTokenRepository.findByTokenHash(AuthService.hash("token"))).thenReturn(Optional.of(stored));

        authService.logout("token");

        assertThat(stored.isRevoked()).isTrue();
    }

    // ---------- helpers ----------

    private void stubTokenCreation() {
        when(jwtService.generateAccessToken(any())).thenReturn("access-token");
        when(jwtService.getAccessTokenTtl()).thenReturn(Duration.ofMinutes(15));
    }

    private static User user(Long id) {
        User user = new User("jane@example.com", "hashed", "Jane Doe", null, Role.CUSTOMER);
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }
}
