package sodresoftwares.login.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sodresoftwares.login.dto.AuthenticationDTO;
import sodresoftwares.login.dto.RegisterDTO;
import sodresoftwares.login.infra.exception.AppException;
import sodresoftwares.login.infra.security.TokenService;
import sodresoftwares.login.model.user.User;
import sodresoftwares.login.model.user.UserRole;
import sodresoftwares.login.repository.UserRepository;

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
        var usernamePassword = new UsernamePasswordAuthenticationToken(data.login(), data.password());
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
        if (this.userRepository.existsByLogin(data.login())) {
            log.warn("Registration failed: login already exists");
            throw new AppException(
                    HttpStatus.CONFLICT,
                    "USER_ALREADY_EXISTS",
                    "User already exists"
            );
        }

        String encryptedPassword = passwordEncoder.encode(data.password());

        User newUser = User.builder()
                .login(data.login())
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

    public record AuthTokens(String accessToken, String refreshToken) {
    }
}
