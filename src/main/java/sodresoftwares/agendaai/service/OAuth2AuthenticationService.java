package sodresoftwares.agendaai.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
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

    private static final int MAX_NAME_LENGTH = 150;

    private final UserRepository userRepository;
    private final RefreshTokenService refreshTokenService;
    private final PasswordEncoder passwordEncoder;

    @Transactional
    public String authenticateWithGoogle(String email, String googleId, String name) {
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
        String resolvedName = resolveDisplayName(name, normalizedEmail);

        User finalUser = userRepository.findByGoogleId(normalizedGoogleId)
                .map(existingGoogleUser -> syncEmailIfChanged(existingGoogleUser, normalizedEmail))
                .orElseGet(() -> linkOrProvisionUser(normalizedEmail, normalizedGoogleId, resolvedName));

        MDC.put("userId", finalUser.getId());

        if (!finalUser.isEnabled()) {
            log.warn("OAuth2 authentication blocked: account is disabled");
            throw new AppException(
                    HttpStatus.FORBIDDEN,
                    "ACCOUNT_DISABLED",
                    "Account is disabled."
            );
        }

        return refreshTokenService.createRefreshToken(finalUser);
    }

    private User syncEmailIfChanged(User existingGoogleUser, String normalizedEmail) {
        MDC.put("userId", existingGoogleUser.getId());
        if (!normalizedEmail.equals(existingGoogleUser.getLogin())) {
            existingGoogleUser.setLogin(normalizedEmail);
            User updatedUser = userRepository.saveAndFlush(existingGoogleUser);
            log.info("Synced OAuth2 user email");
            return updatedUser;
        }
        return existingGoogleUser;
    }

    private User linkOrProvisionUser(String normalizedEmail, String normalizedGoogleId, String resolvedName) {
        return userRepository.findByLogin(normalizedEmail)
                .map(existingUser -> {
                    MDC.put("userId", existingUser.getId());
                    existingUser.setGoogleId(normalizedGoogleId);
                    if (!existingUser.isEmailVerified()) {
                        existingUser.setEmailVerified(true);
                    }
                    User linkedUser = userRepository.saveAndFlush(existingUser);
                    log.info("Linked Google account to existing user");
                    return linkedUser;
                })
                .orElseGet(() -> {
                    User newUser = User.builder()
                            .login(normalizedEmail)
                            .name(resolvedName)
                            .googleId(normalizedGoogleId)
                            .password(passwordEncoder.encode(UUID.randomUUID().toString()))
                            .role(UserRole.PROFESSIONAL)
                            .isActive(true)
                            .tutorialCompleted(false)
                            .emailVerified(true)
                            .build();
                    User savedUser = userRepository.saveAndFlush(newUser);
                    MDC.put("userId", savedUser.getId());
                    log.info("Provisioned new OAuth2 user");
                    return savedUser;
                });
    }

    private String resolveDisplayName(String rawName, String normalizedEmail) {
        String candidate;
        if (rawName != null && !rawName.isBlank()) {
            candidate = rawName.trim();
        } else {
            int atIndex = normalizedEmail.indexOf('@');
            candidate = atIndex > 0 ? normalizedEmail.substring(0, atIndex) : normalizedEmail;
        }
        return candidate.length() > MAX_NAME_LENGTH ? candidate.substring(0, MAX_NAME_LENGTH) : candidate;
    }
}
