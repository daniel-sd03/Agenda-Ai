package sodresoftwares.agendaai.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sodresoftwares.agendaai.dto.AuthenticationDTO;
import sodresoftwares.agendaai.infra.exception.AppException;
import sodresoftwares.agendaai.infra.security.TokenService;
import sodresoftwares.agendaai.model.user.User;

import java.util.Locale;
import java.util.Objects;

@Service
@Slf4j
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AuthenticationService {

    private final AuthenticationManager authenticationManager;
    private final TokenService tokenService;
    private final RefreshTokenService refreshTokenService;
    private final LgpdConsentService lgpdConsentService;

    @Transactional
    public AuthTokens login(AuthenticationDTO data) {
        String normalizedLogin = normalizeLogin(data.login());
        var usernamePassword = new UsernamePasswordAuthenticationToken(normalizedLogin, data.password());
        var auth = this.authenticationManager.authenticate(usernamePassword);

        User loggedUser = (User) Objects.requireNonNull(auth.getPrincipal());

        MDC.put("userId", loggedUser.getId());
        log.info("User authenticated successfully");

        String lgpdVersion = lgpdConsentService.getLatestAcceptedVersion(loggedUser.getId()).orElse(null);
        String accessToken = tokenService.generateToken(loggedUser, lgpdVersion);
        String refreshToken = refreshTokenService.createRefreshToken(loggedUser);

        return new AuthTokens(accessToken, refreshToken);
    }

    @Transactional(noRollbackFor = AppException.class)
    public AuthTokens refresh(String rawRefreshToken) {
        RefreshTokenService.RotatedRefreshToken rotated = refreshTokenService.rotateRefreshToken(rawRefreshToken);
        String lgpdVersion = lgpdConsentService.getLatestAcceptedVersion(rotated.user().getId()).orElse(null);
        String accessToken = tokenService.generateToken(rotated.user(), lgpdVersion);
        return new AuthTokens(accessToken, rotated.rawRefreshToken());
    }

    @Transactional
    public void logout(String rawRefreshToken) {
        refreshTokenService.revokeRefreshToken(rawRefreshToken);
    }

    private String normalizeLogin(String login) {
        return login.trim().toLowerCase(Locale.ROOT);
    }

    public record AuthTokens(String accessToken, String refreshToken) {
    }
}
