package sodresoftwares.agendaai.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sodresoftwares.agendaai.infra.exception.AppException;
import sodresoftwares.agendaai.model.user.User;
import sodresoftwares.agendaai.model.user.UserRole;
import sodresoftwares.agendaai.repository.UserRepository;

import java.util.Locale;
import java.util.UUID;

@Service
@Slf4j
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OAuth2AuthenticationService {

    private final UserRepository userRepository;
    private final RefreshTokenService refreshTokenService;
    private final PasswordEncoder passwordEncoder;

    @Transactional
    public String authenticateWithGoogle(String email, String googleId) {
        if (email == null || email.isBlank() || googleId == null || googleId.isBlank()) {
            log.warn("OAuth2 provisioning failed: missing required email or googleId");
            throw new AppException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_OAUTH2_PROFILE",
                    "OAuth2 profile is missing required email or identifier."
            );
        }

        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
        String normalizedGoogleId = googleId.trim();

        User finalUser = userRepository.findByGoogleId(normalizedGoogleId)
                .map(existingGoogleUser -> syncEmailIfChanged(existingGoogleUser, normalizedEmail))
                .orElseGet(() -> linkOrProvisionUser(normalizedEmail, normalizedGoogleId));

        return refreshTokenService.createRefreshToken(finalUser);
    }

    private User syncEmailIfChanged(User existingGoogleUser, String normalizedEmail) {
        if (!normalizedEmail.equals(existingGoogleUser.getLogin())) {
            existingGoogleUser.setLogin(normalizedEmail);
            User updatedUser = userRepository.saveAndFlush(existingGoogleUser);
            log.info("Synced OAuth2 user email for userId={}", updatedUser.getId());
            return updatedUser;
        }
        return existingGoogleUser;
    }

    private User linkOrProvisionUser(String normalizedEmail, String normalizedGoogleId) {
        return userRepository.findByLogin(normalizedEmail)
                .map(existingUser -> {
                    existingUser.setGoogleId(normalizedGoogleId);
                    User linkedUser = userRepository.saveAndFlush(existingUser);
                    log.info("Linked Google account to existing userId={}", linkedUser.getId());
                    return linkedUser;
                })
                .orElseGet(() -> {
                    User newUser = User.builder()
                            .login(normalizedEmail)
                            .googleId(normalizedGoogleId)
                            .password(passwordEncoder.encode(UUID.randomUUID().toString()))
                            .role(UserRole.USER)
                            .build();
                    User savedUser = userRepository.saveAndFlush(newUser);
                    log.info("Provisioned new OAuth2 user with userId={}", savedUser.getId());
                    return savedUser;
                });
    }
}
