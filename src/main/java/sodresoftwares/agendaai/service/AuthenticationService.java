package sodresoftwares.agendaai.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sodresoftwares.agendaai.dto.AuthenticationDTO;
import sodresoftwares.agendaai.dto.RegisterDTO;
import sodresoftwares.agendaai.infra.exception.AppException;
import sodresoftwares.agendaai.infra.security.TokenService;
import sodresoftwares.agendaai.model.user.User;
import sodresoftwares.agendaai.model.user.UserRole;
import sodresoftwares.agendaai.repository.UserRepository;

import java.util.Locale;
import java.util.Objects;

@Service
@Slf4j
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AuthenticationService {

    private final AuthenticationManager authenticationManager;
    private final UserRepository userRepository;
    private final TokenService tokenService;
    private final RefreshTokenService refreshTokenService;
    private final PasswordEncoder passwordEncoder;

    @Transactional
    public AuthTokens login(AuthenticationDTO data) {
        String normalizedLogin = normalizeLogin(data.login());
        var usernamePassword = new UsernamePasswordAuthenticationToken(normalizedLogin, data.password());
        var auth = this.authenticationManager.authenticate(usernamePassword);

        User loggedUser = (User) Objects.requireNonNull(auth.getPrincipal());

        MDC.put("userId", loggedUser.getId());
        log.info("User authenticated successfully");

        String accessToken = tokenService.generateToken(loggedUser);
        String refreshToken = refreshTokenService.createRefreshToken(loggedUser);

        return new AuthTokens(accessToken, refreshToken);
    }

    @Transactional
    public void register(RegisterDTO data) {
        String normalizedLogin = normalizeLogin(data.login());
        if (this.userRepository.existsByLogin(normalizedLogin)) {
            log.warn("Registration failed: login already exists");
            throw new AppException(
                    HttpStatus.CONFLICT,
                    "USER_ALREADY_EXISTS",
                    "User already exists"
            );
        }

        String encryptedPassword = passwordEncoder.encode(data.password());

        User newUser = User.builder()
                .login(normalizedLogin)
                .password(encryptedPassword)
                .role(UserRole.USER)
                .build();

        User savedUser = userRepository.save(newUser);

        log.info("User registered with role {}", savedUser.getRole());
    }

    @Transactional(noRollbackFor = AppException.class)
    public AuthTokens refresh(String rawRefreshToken) {
        RefreshTokenService.RotatedRefreshToken rotated = refreshTokenService.rotateRefreshToken(rawRefreshToken);
        String accessToken = tokenService.generateToken(rotated.user());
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
