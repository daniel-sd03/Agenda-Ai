package sodresoftwares.agendaai.infra.security;

import com.auth0.jwt.JWT;
import com.auth0.jwt.JWTCreator;
import com.auth0.jwt.JWTVerifier;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.exceptions.JWTCreationException;
import com.auth0.jwt.exceptions.JWTVerificationException;
import com.auth0.jwt.interfaces.DecodedJWT;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import sodresoftwares.agendaai.infra.exception.AppException;
import sodresoftwares.agendaai.model.user.User;
import sodresoftwares.agendaai.model.user.UserRole;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

@Service
@Slf4j
public class TokenService {

    private static final String CLAIM_USER_ID = "userId";
    private static final String CLAIM_ROLE = "role";
    private static final String CLAIM_EMAIL_VERIFIED = "emailVerified";
    private static final String CLAIM_LGPD_VERSION = "lgpdVersion";

    private final String issuer;
    private final long expirationMinutes;
    private final Algorithm algorithm;
    private final JWTVerifier verifier;

    public TokenService(
            @Value("${api.security.token.secret}") String secret,
            @Value("${api.security.token.issuer:agenda-ai}") String issuer,
            @Value("${api.security.token.expiration-minutes:45}") long expirationMinutes) {
        this.issuer = issuer;
        this.expirationMinutes = expirationMinutes;
        this.algorithm = Algorithm.HMAC256(secret);
        this.verifier = JWT.require(this.algorithm)
                .withIssuer(this.issuer)
                .build();
    }

    public String generateToken(User user, String lgpdVersion) {
        if (user == null || user.getId() == null || user.getLogin() == null || user.getRole() == null) {
            log.error("Failed to generate JWT: user or required claims are missing");
            throw new AppException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "TOKEN_GENERATION_ERROR",
                    "Error while generating authentication token."
            );
        }

        try {
            Instant now = Instant.now();
            JWTCreator.Builder builder = JWT.create()
                    .withIssuer(issuer)
                    .withSubject(user.getLogin())
                    .withClaim(CLAIM_USER_ID, user.getId())
                    .withClaim(CLAIM_ROLE, user.getRole().name())
                    .withClaim(CLAIM_EMAIL_VERIFIED, user.isEmailVerified())
                    .withIssuedAt(now)
                    .withExpiresAt(now.plus(expirationMinutes, ChronoUnit.MINUTES));

            if (lgpdVersion != null && !lgpdVersion.isBlank()) {
                builder.withClaim(CLAIM_LGPD_VERSION, lgpdVersion.trim());
            }

            return builder.sign(algorithm);
        } catch (JWTCreationException ex) {
            log.error("Failed to generate JWT", ex);
            throw new AppException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "TOKEN_GENERATION_ERROR",
                    "Error while generating authentication token."
            );
        }
    }

    public Optional<TokenClaims> validateToken(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }

        try {
            DecodedJWT decodedJWT = verifier.verify(token);
            String login = decodedJWT.getSubject();
            String userId = decodedJWT.getClaim(CLAIM_USER_ID).asString();
            String roleName = decodedJWT.getClaim(CLAIM_ROLE).asString();

            if (login == null || login.isBlank()
                    || userId == null || userId.isBlank()
                    || roleName == null || roleName.isBlank()) {
                log.warn("JWT validation failed: missing required claims");
                return Optional.empty();
            }

            UserRole role = UserRole.valueOf(roleName);
            boolean emailVerified = Boolean.TRUE.equals(decodedJWT.getClaim(CLAIM_EMAIL_VERIFIED).asBoolean());
            String rawLgpdVersion = decodedJWT.getClaim(CLAIM_LGPD_VERSION).asString();
            String lgpdVersion = (rawLgpdVersion == null || rawLgpdVersion.isBlank()) ? null : rawLgpdVersion.trim();

            return Optional.of(new TokenClaims(userId, login, role, emailVerified, lgpdVersion));
        } catch (JWTVerificationException | IllegalArgumentException ex) {
            log.warn("JWT validation failed: {}", ex.getMessage());
            return Optional.empty();
        }
    }

    public record TokenClaims(
            String userId,
            String login,
            UserRole role,
            boolean emailVerified,
            String lgpdVersion
    ) {}
}
