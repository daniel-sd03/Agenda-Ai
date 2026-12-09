package sodresoftwares.agendaai.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sodresoftwares.agendaai.infra.exception.AppException;
import sodresoftwares.agendaai.model.token.RefreshToken;
import sodresoftwares.agendaai.model.user.User;
import sodresoftwares.agendaai.repository.RefreshTokenRepository;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;

@Service
@Slf4j
@Transactional(readOnly = true)
public class RefreshTokenService {

    public static final String REFRESH_TOKEN_COOKIE_NAME = "refresh_token";
    private static final String REFRESH_TOKEN_COOKIE_PATH = "/api/auth";
    private static final int TOKEN_BYTE_LENGTH = 32;
    private static final String HASH_ALGORITHM = "SHA-256";
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final RefreshTokenRepository refreshTokenRepository;
    private final long expirationMs;
    private final String cookieDomain;
    private final boolean cookieSecure;
    private final String cookieSameSite;

    public RefreshTokenService(
            RefreshTokenRepository refreshTokenRepository,
            @Value("${api.security.refresh-token.expiration-ms:2592000000}") long expirationMs,
            @Value("${app.security.cookie.domain:}") String cookieDomain,
            @Value("${app.security.cookie.secure:false}") boolean cookieSecure,
            @Value("${app.security.cookie.same-site:Lax}") String cookieSameSite) {
        this.refreshTokenRepository = refreshTokenRepository;
        this.expirationMs = expirationMs;
        this.cookieDomain = cookieDomain;
        this.cookieSecure = cookieSecure;
        this.cookieSameSite = cookieSameSite;
    }

    @Transactional
    public String createRefreshToken(User user) {
        if (user == null || user.getId() == null) {
            log.error("Failed to create refresh token: user or user ID is missing");
            throw new AppException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "REFRESH_TOKEN_CREATION_ERROR",
                    "Error while creating refresh token."
            );
        }

        String rawToken = generateOpaqueToken();
        RefreshToken refreshToken = RefreshToken.builder()
                .tokenHash(hashToken(rawToken))
                .user(user)
                .expiresAt(Instant.now().plusMillis(expirationMs))
                .revoked(false)
                .build();

        refreshTokenRepository.save(refreshToken);
        log.info("Created refresh token for userId={}", user.getId());
        return rawToken;
    }

    @Transactional(noRollbackFor = AppException.class)
    public RotatedRefreshToken rotateRefreshToken(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            log.warn("Refresh token rotation failed: token is missing or blank");
            throw new AppException(
                    HttpStatus.UNAUTHORIZED,
                    "INVALID_REFRESH_TOKEN",
                    "Refresh token is missing or invalid."
            );
        }

        String tokenHash = hashToken(rawToken);
        RefreshToken existingToken = refreshTokenRepository.findByTokenHashWithUserForUpdate(tokenHash)
                .orElseThrow(() -> {
                    log.warn("Refresh token rotation failed: token not found");
                    return new AppException(
                            HttpStatus.UNAUTHORIZED,
                            "INVALID_REFRESH_TOKEN",
                            "Refresh token is missing or invalid."
                    );
                });

        User user = existingToken.getUser();

        if (existingToken.isRevoked()) {
            log.warn("Refresh token reuse detected for userId={}. Revoking all active refresh tokens.", user.getId());
            refreshTokenRepository.revokeAllActiveByUserId(user.getId());
            throw new AppException(
                    HttpStatus.UNAUTHORIZED,
                    "REFRESH_TOKEN_REUSED",
                    "Refresh token has already been used. Please sign in again."
            );
        }

        if (!existingToken.getExpiresAt().isAfter(Instant.now())) {
            existingToken.setRevoked(true);
            refreshTokenRepository.save(existingToken);
            log.warn("Refresh token expired for userId={}", user.getId());
            throw new AppException(
                    HttpStatus.UNAUTHORIZED,
                    "REFRESH_TOKEN_EXPIRED",
                    "Refresh token has expired. Please sign in again."
            );
        }

        existingToken.setRevoked(true);
        refreshTokenRepository.save(existingToken);

        String newRawToken = createRefreshToken(user);
        log.info("Rotated refresh token for userId={}", user.getId());
        return new RotatedRefreshToken(user, newRawToken);
    }

    @Transactional
    public void revokeRefreshToken(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return;
        }

        refreshTokenRepository.findByTokenHash(hashToken(rawToken))
                .ifPresent(token -> {
                    if (!token.isRevoked()) {
                        token.setRevoked(true);
                        refreshTokenRepository.save(token);
                        log.info("Revoked refresh token id={}", token.getId());
                    }
                });
    }

    public ResponseCookie buildRefreshTokenCookie(String rawToken) {
        return baseCookieBuilder(rawToken)
                .maxAge(Duration.ofMillis(expirationMs))
                .build();
    }

    public ResponseCookie buildClearRefreshTokenCookie() {
        return baseCookieBuilder("")
                .maxAge(Duration.ZERO)
                .build();
    }

    String hashToken(String rawToken) {
        try {
            MessageDigest digest = MessageDigest.getInstance(HASH_ALGORITHM);
            byte[] hashedBytes = digest.digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashedBytes);
        } catch (NoSuchAlgorithmException ex) {
            log.error("Hashing algorithm {} is not available", HASH_ALGORITHM, ex);
            throw new AppException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "TOKEN_HASHING_ERROR",
                    "Error while processing authentication token."
            );
        }
    }

    private String generateOpaqueToken() {
        byte[] randomBytes = new byte[TOKEN_BYTE_LENGTH];
        SECURE_RANDOM.nextBytes(randomBytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
    }

    private ResponseCookie.ResponseCookieBuilder baseCookieBuilder(String value) {
        ResponseCookie.ResponseCookieBuilder builder = ResponseCookie.from(REFRESH_TOKEN_COOKIE_NAME, value)
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite(cookieSameSite)
                .path(REFRESH_TOKEN_COOKIE_PATH);

        if (cookieDomain != null && !cookieDomain.isBlank()) {
            builder.domain(cookieDomain.trim());
        }

        return builder;
    }

    public record RotatedRefreshToken(User user, String rawRefreshToken) {
    }
}
