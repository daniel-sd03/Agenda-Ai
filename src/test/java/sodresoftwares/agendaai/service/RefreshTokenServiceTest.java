package sodresoftwares.agendaai.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import sodresoftwares.agendaai.infra.exception.AppException;
import sodresoftwares.agendaai.model.token.RefreshToken;
import sodresoftwares.agendaai.model.user.User;
import sodresoftwares.agendaai.model.user.UserRole;
import sodresoftwares.agendaai.repository.RefreshTokenRepository;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("RefreshTokenService Tests")
class RefreshTokenServiceTest {

    private static final long EXPIRATION_MS = 2_592_000_000L;

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    private RefreshTokenService refreshTokenService;
    private User testUser;

    @BeforeEach
    void setUp() {
        refreshTokenService = new RefreshTokenService(
                refreshTokenRepository,
                EXPIRATION_MS,
                "",
                false,
                "Lax"
        );

        testUser = User.builder()
                .id("user-123")
                .login("user@test.com")
                .role(UserRole.PROFESSIONAL)
                .build();
    }

    @Test
    @DisplayName("Should create opaque refresh token and persist only its SHA-256 hash")
    void shouldCreateRefreshTokenAndPersistOnlyHash() {
        when(refreshTokenRepository.save(any(RefreshToken.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        String rawToken = refreshTokenService.createRefreshToken(testUser);

        assertThat(rawToken).isNotBlank();

        ArgumentCaptor<RefreshToken> captor = ArgumentCaptor.forClass(RefreshToken.class);
        verify(refreshTokenRepository).save(captor.capture());

        RefreshToken saved = captor.getValue();
        assertThat(saved.getTokenHash()).hasSize(64);
        assertThat(saved.getTokenHash()).isNotEqualTo(rawToken);
        assertThat(saved.getTokenHash()).isEqualTo(refreshTokenService.hashToken(rawToken));
        assertThat(saved.getUser()).isEqualTo(testUser);
        assertThat(saved.isRevoked()).isFalse();
        assertThat(saved.getExpiresAt()).isAfter(Instant.now().plusMillis(EXPIRATION_MS - 10_000L));
    }

    @Test
    @DisplayName("Should throw AppException when creating refresh token without valid user ID")
    void shouldThrowWhenCreatingRefreshTokenForInvalidUser() {
        User userWithoutId = User.builder().login("user@test.com").build();

        assertThatThrownBy(() -> refreshTokenService.createRefreshToken(userWithoutId))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
                    assertThat(appEx.getErrorCode()).isEqualTo("REFRESH_TOKEN_CREATION_ERROR");
                });

        verifyNoInteractions(refreshTokenRepository);
    }

    @Test
    @DisplayName("Should rotate valid refresh token atomically and revoke previous token")
    void shouldRotateValidRefreshToken() {
        String oldRawToken = "valid-opaque-refresh-token";
        String oldHash = refreshTokenService.hashToken(oldRawToken);
        RefreshToken existingToken = RefreshToken.builder()
                .id("rt-1")
                .tokenHash(oldHash)
                .user(testUser)
                .expiresAt(Instant.now().plusSeconds(3600))
                .revoked(false)
                .build();

        when(refreshTokenRepository.findByTokenHashWithUserForUpdate(oldHash))
                .thenReturn(Optional.of(existingToken));
        when(refreshTokenRepository.save(any(RefreshToken.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        RefreshTokenService.RotatedRefreshToken rotated = refreshTokenService.rotateRefreshToken(oldRawToken);

        assertThat(rotated.user()).isEqualTo(testUser);
        assertThat(rotated.rawRefreshToken()).isNotBlank().isNotEqualTo(oldRawToken);
        assertThat(existingToken.isRevoked()).isTrue();

        verify(refreshTokenRepository, times(2)).save(any(RefreshToken.class));
        verify(refreshTokenRepository, never()).revokeAllActiveByUserId(any());
    }

    @Test
    @DisplayName("Should throw 401 INVALID_REFRESH_TOKEN when token is null or blank")
    void shouldThrowWhenRotatingNullOrBlankToken() {
        assertThatThrownBy(() -> refreshTokenService.rotateRefreshToken(null))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
                    assertThat(appEx.getErrorCode()).isEqualTo("INVALID_REFRESH_TOKEN");
                });

        assertThatThrownBy(() -> refreshTokenService.rotateRefreshToken("   "))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
                    assertThat(appEx.getErrorCode()).isEqualTo("INVALID_REFRESH_TOKEN");
                });

        verifyNoInteractions(refreshTokenRepository);
    }

    @Test
    @DisplayName("Should throw 401 INVALID_REFRESH_TOKEN when token is not found")
    void shouldThrowWhenRotatingUnknownToken() {
        String unknownRawToken = "unknown-token";
        String hash = refreshTokenService.hashToken(unknownRawToken);

        when(refreshTokenRepository.findByTokenHashWithUserForUpdate(hash))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> refreshTokenService.rotateRefreshToken(unknownRawToken))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
                    assertThat(appEx.getErrorCode()).isEqualTo("INVALID_REFRESH_TOKEN");
                });

        verify(refreshTokenRepository, never()).save(any());
        verify(refreshTokenRepository, never()).revokeAllActiveByUserId(any());
    }

    @Test
    @DisplayName("Should revoke all active user tokens and throw 401 REFRESH_TOKEN_REUSED on reused token")
    void shouldRevokeAllUserTokensWhenReusedTokenIsDetected() {
        String reusedRawToken = "reused-token";
        String hash = refreshTokenService.hashToken(reusedRawToken);
        RefreshToken revokedToken = RefreshToken.builder()
                .id("rt-revoked")
                .tokenHash(hash)
                .user(testUser)
                .expiresAt(Instant.now().plusSeconds(3600))
                .revoked(true)
                .build();

        when(refreshTokenRepository.findByTokenHashWithUserForUpdate(hash))
                .thenReturn(Optional.of(revokedToken));

        assertThatThrownBy(() -> refreshTokenService.rotateRefreshToken(reusedRawToken))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
                    assertThat(appEx.getErrorCode()).isEqualTo("REFRESH_TOKEN_REUSED");
                });

        verify(refreshTokenRepository).revokeAllActiveByUserId("user-123");
        verify(refreshTokenRepository, never()).save(any());
    }

    @Test
    @DisplayName("Should mark expired token as revoked and throw 401 REFRESH_TOKEN_EXPIRED")
    void shouldRevokeAndThrowWhenTokenIsExpired() {
        String expiredRawToken = "expired-token";
        String hash = refreshTokenService.hashToken(expiredRawToken);
        RefreshToken expiredToken = RefreshToken.builder()
                .id("rt-expired")
                .tokenHash(hash)
                .user(testUser)
                .expiresAt(Instant.now().minusSeconds(60))
                .revoked(false)
                .build();

        when(refreshTokenRepository.findByTokenHashWithUserForUpdate(hash))
                .thenReturn(Optional.of(expiredToken));

        assertThatThrownBy(() -> refreshTokenService.rotateRefreshToken(expiredRawToken))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
                    assertThat(appEx.getErrorCode()).isEqualTo("REFRESH_TOKEN_EXPIRED");
                });

        assertThat(expiredToken.isRevoked()).isTrue();
        verify(refreshTokenRepository).save(expiredToken);
        verify(refreshTokenRepository, never()).revokeAllActiveByUserId(any());
    }

    @Test
    @DisplayName("Should revoke active refresh token on logout")
    void shouldRevokeActiveTokenOnLogout() {
        String rawToken = "active-token";
        String hash = refreshTokenService.hashToken(rawToken);
        RefreshToken activeToken = RefreshToken.builder()
                .id("rt-active")
                .tokenHash(hash)
                .user(testUser)
                .expiresAt(Instant.now().plusSeconds(3600))
                .revoked(false)
                .build();

        when(refreshTokenRepository.findByTokenHash(hash)).thenReturn(Optional.of(activeToken));

        refreshTokenService.revokeRefreshToken(rawToken);

        assertThat(activeToken.isRevoked()).isTrue();
        verify(refreshTokenRepository).save(activeToken);
    }

    @Test
    @DisplayName("Should handle logout idempotently when token is null, unknown or already revoked")
    void shouldHandleLogoutIdempotently() {
        refreshTokenService.revokeRefreshToken(null);
        refreshTokenService.revokeRefreshToken("  ");

        String alreadyRevokedRaw = "already-revoked";
        String alreadyRevokedHash = refreshTokenService.hashToken(alreadyRevokedRaw);
        RefreshToken revokedToken = RefreshToken.builder()
                .id("rt-1")
                .tokenHash(alreadyRevokedHash)
                .user(testUser)
                .revoked(true)
                .build();
        when(refreshTokenRepository.findByTokenHash(alreadyRevokedHash))
                .thenReturn(Optional.of(revokedToken));

        refreshTokenService.revokeRefreshToken(alreadyRevokedRaw);

        verify(refreshTokenRepository, never()).save(any());
    }

    @Test
    @DisplayName("Should build HttpOnly refresh and clear cookies with configured domain, secure and SameSite")
    void shouldBuildCookiesWithConfiguredAttributes() {
        RefreshTokenService prodService = new RefreshTokenService(
                refreshTokenRepository,
                EXPIRATION_MS,
                "example.com",
                true,
                "None"
        );

        ResponseCookie setCookie = prodService.buildRefreshTokenCookie("opaque-value");
        assertThat(setCookie.getName()).isEqualTo(RefreshTokenService.REFRESH_TOKEN_COOKIE_NAME);
        assertThat(setCookie.getValue()).isEqualTo("opaque-value");
        assertThat(setCookie.isHttpOnly()).isTrue();
        assertThat(setCookie.isSecure()).isTrue();
        assertThat(setCookie.getDomain()).isEqualTo("example.com");
        assertThat(setCookie.getSameSite()).isEqualTo("None");
        assertThat(setCookie.getPath()).isEqualTo("/api/auth");
        assertThat(setCookie.getMaxAge()).isEqualTo(Duration.ofMillis(EXPIRATION_MS));

        ResponseCookie clearCookie = prodService.buildClearRefreshTokenCookie();
        assertThat(clearCookie.getName()).isEqualTo(RefreshTokenService.REFRESH_TOKEN_COOKIE_NAME);
        assertThat(clearCookie.getValue()).isEmpty();
        assertThat(clearCookie.isHttpOnly()).isTrue();
        assertThat(clearCookie.isSecure()).isTrue();
        assertThat(clearCookie.getDomain()).isEqualTo("example.com");
        assertThat(clearCookie.getSameSite()).isEqualTo("None");
        assertThat(clearCookie.getPath()).isEqualTo("/api/auth");
        assertThat(clearCookie.getMaxAge()).isEqualTo(Duration.ZERO);
    }

    @Test
    @DisplayName("Should omit domain attribute when cookie domain property is blank")
    void shouldOmitDomainWhenBlank() {
        ResponseCookie cookie = refreshTokenService.buildRefreshTokenCookie("opaque-value");
        assertThat(cookie.getDomain()).isNull();
        assertThat(cookie.isHttpOnly()).isTrue();
        assertThat(cookie.isSecure()).isFalse();
        assertThat(cookie.getSameSite()).isEqualTo("Lax");
        assertThat(cookie.getPath()).isEqualTo("/api/auth");
    }
}
