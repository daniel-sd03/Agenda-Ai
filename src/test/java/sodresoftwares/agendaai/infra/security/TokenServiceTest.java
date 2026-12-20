package sodresoftwares.agendaai.infra.security;

import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import sodresoftwares.agendaai.infra.exception.AppException;
import sodresoftwares.agendaai.model.user.User;
import sodresoftwares.agendaai.model.user.UserRole;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@ExtendWith(MockitoExtension.class)
@DisplayName("TokenService Tests")
class TokenServiceTest {

    private static final String TEST_SECRET = "test-secret-key-for-testing-purposes-only";
    private static final String TEST_ISSUER = "agenda-ai";
    private static final long EXPIRATION_MINUTES = 45L;

    private TokenService tokenService;
    private User testUser;

    @BeforeEach
    void setUp() {
        tokenService = new TokenService(TEST_SECRET, TEST_ISSUER, EXPIRATION_MINUTES);

        testUser = User.builder()
                .id("user-123")
                .login("test@example.com")
                .role(UserRole.PROFESSIONAL)
                .emailVerified(true)
                .build();
    }

    @Test
    @DisplayName("Should generate token successfully with issuer, claims, lgpdVersion and expiration")
    void shouldGenerateTokenSuccessfully() {
        String token = tokenService.generateToken(testUser, "1.0");

        assertThat(token).isNotNull().isNotEmpty().contains(".");

        var decoded = JWT.require(Algorithm.HMAC256(TEST_SECRET))
                .withIssuer(TEST_ISSUER)
                .build()
                .verify(token);

        assertThat(decoded.getIssuer()).isEqualTo(TEST_ISSUER);
        assertThat(decoded.getSubject()).isEqualTo("test@example.com");
        assertThat(decoded.getClaim("userId").asString()).isEqualTo("user-123");
        assertThat(decoded.getClaim("role").asString()).isEqualTo("PROFESSIONAL");
        assertThat(decoded.getClaim("emailVerified").asBoolean()).isTrue();
        assertThat(decoded.getClaim("lgpdVersion").asString()).isEqualTo("1.0");
        assertThat(decoded.getIssuedAtAsInstant()).isNotNull();
        assertThat(decoded.getExpiresAtAsInstant())
                .isAfter(Instant.now().plus(EXPIRATION_MINUTES - 1, ChronoUnit.MINUTES))
                .isBefore(Instant.now().plus(EXPIRATION_MINUTES + 1, ChronoUnit.MINUTES));
    }

    @Test
    @DisplayName("Should validate correct token and extract stateless claims including lgpdVersion")
    void shouldValidateCorrectTokenSuccessfully() {
        String token = tokenService.generateToken(testUser, "1.0");

        Optional<TokenService.TokenClaims> result = tokenService.validateToken(token);

        assertThat(result).isPresent();
        assertThat(result.get().userId()).isEqualTo("user-123");
        assertThat(result.get().login()).isEqualTo("test@example.com");
        assertThat(result.get().role()).isEqualTo(UserRole.PROFESSIONAL);
        assertThat(result.get().emailVerified()).isTrue();
        assertThat(result.get().lgpdVersion()).isEqualTo("1.0");
    }

    @Test
    @DisplayName("Should generate and validate token with null lgpdVersion safely")
    void shouldHandleNullLgpdVersionSafely() {
        String token = tokenService.generateToken(testUser, null);

        Optional<TokenService.TokenClaims> result = tokenService.validateToken(token);

        assertThat(result).isPresent();
        assertThat(result.get().lgpdVersion()).isNull();
    }

    @Test
    @DisplayName("Should default emailVerified to false and lgpdVersion to null when claims are absent from token")
    void shouldDefaultEmailVerifiedToFalseWhenClaimAbsent() {
        String tokenWithoutEmailVerifiedClaim = JWT.create()
                .withIssuer(TEST_ISSUER)
                .withSubject("test@example.com")
                .withClaim("userId", "user-123")
                .withClaim("role", "PROFESSIONAL")
                .withExpiresAt(Instant.now().plus(10, ChronoUnit.MINUTES))
                .sign(Algorithm.HMAC256(TEST_SECRET));

        Optional<TokenService.TokenClaims> result = tokenService.validateToken(tokenWithoutEmailVerifiedClaim);

        assertThat(result).isPresent();
        assertThat(result.get().emailVerified()).isFalse();
        assertThat(result.get().lgpdVersion()).isNull();
    }

    @Test
    @DisplayName("Should throw AppException when required user claims are missing")
    void shouldThrowWhenUserClaimsMissing() {
        User invalidUser = User.builder().login("test@example.com").build();

        assertThatThrownBy(() -> tokenService.generateToken(invalidUser, "1.0"))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
                    assertThat(appEx.getErrorCode()).isEqualTo("TOKEN_GENERATION_ERROR");
                });
    }

    @Test
    @DisplayName("Should return empty for invalid token")
    void shouldReturnEmptyForInvalidToken() {
        assertThat(tokenService.validateToken("invalid.token.here")).isEmpty();
    }

    @Test
    @DisplayName("Should return empty for tampered token")
    void shouldReturnEmptyForTamperedToken() {
        String token = tokenService.generateToken(testUser, "1.0");
        String tamperedToken = token.substring(0, token.length() - 10) + "0123456789";

        assertThat(tokenService.validateToken(tamperedToken)).isEmpty();
    }

    @Test
    @DisplayName("Should return empty for blank or null token")
    void shouldReturnEmptyForBlankOrNullToken() {
        assertThat(tokenService.validateToken("")).isEmpty();
        assertThat(tokenService.validateToken("   ")).isEmpty();
        assertThat(tokenService.validateToken(null)).isEmpty();
    }

    @Test
    @DisplayName("Should return empty for token with wrong issuer")
    void shouldReturnEmptyForWrongIssuer() {
        String tokenWithWrongIssuer = JWT.create()
                .withIssuer("other-issuer")
                .withSubject("test@example.com")
                .withClaim("userId", "user-123")
                .withClaim("role", "PROFESSIONAL")
                .withExpiresAt(Instant.now().plus(10, ChronoUnit.MINUTES))
                .sign(Algorithm.HMAC256(TEST_SECRET));

        assertThat(tokenService.validateToken(tokenWithWrongIssuer)).isEmpty();
    }

    @Test
    @DisplayName("Should return empty for expired token")
    void shouldReturnEmptyForExpiredToken() {
        String expiredToken = JWT.create()
                .withIssuer(TEST_ISSUER)
                .withSubject("test@example.com")
                .withClaim("userId", "user-123")
                .withClaim("role", "PROFESSIONAL")
                .withExpiresAt(Instant.now().minus(1, ChronoUnit.MINUTES))
                .sign(Algorithm.HMAC256(TEST_SECRET));

        assertThat(tokenService.validateToken(expiredToken)).isEmpty();
    }

    @Test
    @DisplayName("Should return empty when required claims are missing or role is invalid")
    void shouldReturnEmptyWhenClaimsMissingOrRoleInvalid() {
        String missingUserIdToken = JWT.create()
                .withIssuer(TEST_ISSUER)
                .withSubject("test@example.com")
                .withClaim("role", "PROFESSIONAL")
                .withExpiresAt(Instant.now().plus(10, ChronoUnit.MINUTES))
                .sign(Algorithm.HMAC256(TEST_SECRET));

        String invalidRoleToken = JWT.create()
                .withIssuer(TEST_ISSUER)
                .withSubject("test@example.com")
                .withClaim("userId", "user-123")
                .withClaim("role", "UNKNOWN_ROLE")
                .withExpiresAt(Instant.now().plus(10, ChronoUnit.MINUTES))
                .sign(Algorithm.HMAC256(TEST_SECRET));

        assertThat(tokenService.validateToken(missingUserIdToken)).isEmpty();
        assertThat(tokenService.validateToken(invalidRoleToken)).isEmpty();
    }
}
