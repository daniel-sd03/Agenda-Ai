package sodresoftwares.agendaai.service;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sodresoftwares.agendaai.dto.ChangePasswordDTO;
import sodresoftwares.agendaai.dto.UserRegisterDTO;
import sodresoftwares.agendaai.dto.UserResponseDTO;
import sodresoftwares.agendaai.dto.UserUpdateDTO;
import sodresoftwares.agendaai.infra.exception.AppException;
import sodresoftwares.agendaai.infra.security.TokenService;
import sodresoftwares.agendaai.mapper.UserMapper;
import sodresoftwares.agendaai.model.token.VerificationCodeType;
import sodresoftwares.agendaai.model.user.User;
import sodresoftwares.agendaai.model.user.UserRole;
import sodresoftwares.agendaai.repository.RefreshTokenRepository;
import sodresoftwares.agendaai.repository.UserRepository;

import java.util.Locale;

@Service
@Slf4j
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UserService {

    private final UserRepository userRepository;
    private final LgpdConsentService lgpdConsentService;
    private final VerificationCodeService verificationCodeService;
    private final RefreshTokenRepository refreshTokenRepository;
    private final TokenService tokenService;
    private final PasswordEncoder passwordEncoder;
    private final UserMapper userMapper;

    @Transactional
    public UserResponseDTO registerProfessional(UserRegisterDTO data, HttpServletRequest request) {
        return createUser(data, UserRole.PROFESSIONAL, request);
    }

    public UserResponseDTO getCurrentUser(String userId) {
        User user = findActiveUserOrThrow(userId);
        return toUserResponseDTO(user);
    }

    @Transactional
    public UserResponseDTO updateCurrentUser(String userId, UserUpdateDTO data) {
        User user = findActiveUserOrThrow(userId);

        if (data.name() != null) {
            if (data.name().isBlank()) {
                log.warn("Profile update rejected: blank name");
                throw new AppException(
                        HttpStatus.BAD_REQUEST,
                        "INVALID_USER_NAME",
                        "Name must not be blank."
                );
            }
            user.setName(data.name().trim());
        }

        if (data.phone() != null) {
            user.setPhone(normalizeOptionalText(data.phone()));
        }

        if (data.tutorialCompleted() != null) {
            user.setTutorialCompleted(data.tutorialCompleted());
        }

        User updatedUser = userRepository.save(user);
        log.info("Updated user profile");

        return toUserResponseDTO(updatedUser);
    }

    @Transactional
    public void changePassword(String userId, ChangePasswordDTO data) {
        validatePasswordConfirmation(data.newPassword(), data.confirmPassword());

        User user = findActiveUserOrThrow(userId);

        if (!passwordEncoder.matches(data.currentPassword(), user.getPassword())) {
            log.warn("Password change rejected: invalid current password");
            throw new AppException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_CURRENT_PASSWORD",
                    "Current password is incorrect."
            );
        }

        if (passwordEncoder.matches(data.newPassword(), user.getPassword())) {
            log.warn("Password change rejected: new password matches current password");
            throw new AppException(
                    HttpStatus.BAD_REQUEST,
                    "SAME_PASSWORD",
                    "New password must be different from the current password."
            );
        }

        user.setPassword(passwordEncoder.encode(data.newPassword()));
        userRepository.save(user);

        int revokedCount = refreshTokenRepository.revokeAllActiveByUserId(user.getId());
        log.info("Password changed and revokedRefreshTokens={}", revokedCount);
    }

    @Transactional
    public String acceptLgpdConsent(String userId, HttpServletRequest request) {
        User user = findActiveUserOrThrow(userId);
        String acceptedVersion = lgpdConsentService.acceptCurrentTerms(user, request);
        return tokenService.generateToken(user, acceptedVersion);
    }

    private UserResponseDTO createUser(UserRegisterDTO data, UserRole role, HttpServletRequest request) {
        validatePasswordConfirmation(data.password(), data.confirmPassword());

        String normalizedLogin = normalizeLogin(data.login());
        if (userRepository.existsByLogin(normalizedLogin)) {
            log.warn("Registration failed: login already exists");
            throw new AppException(
                    HttpStatus.CONFLICT,
                    "USER_ALREADY_EXISTS",
                    "User already exists"
            );
        }

        User newUser = User.builder()
                .login(normalizedLogin)
                .password(passwordEncoder.encode(data.password()))
                .name(data.name().trim())
                .phone(normalizeOptionalText(data.phone()))
                .role(role)
                .isActive(true)
                .tutorialCompleted(false)
                .emailVerified(false)
                .build();

        User savedUser = userRepository.save(newUser);
        MDC.put("userId", savedUser.getId());
        log.info("Registered user with role {}", savedUser.getRole());

        String acceptedVersion = lgpdConsentService.registerConsentForNewUser(savedUser, request);
        verificationCodeService.issueCode(savedUser, VerificationCodeType.EMAIL_VERIFICATION);

        return userMapper.toResponseDTO(savedUser, true, acceptedVersion);
    }

    private UserResponseDTO toUserResponseDTO(User user) {
        String acceptedVersion = lgpdConsentService.getLatestAcceptedVersion(user.getId()).orElse(null);
        boolean lgpdAccepted = lgpdConsentService.isCurrentVersion(acceptedVersion);
        return userMapper.toResponseDTO(user, lgpdAccepted, acceptedVersion);
    }

    private void validatePasswordConfirmation(String password, String confirmPassword) {
        if (!password.equals(confirmPassword)) {
            log.warn("Password validation failed: passwords do not match");
            throw new AppException(
                    HttpStatus.BAD_REQUEST,
                    "PASSWORD_MISMATCH",
                    "Passwords do not match."
            );
        }
    }

    private User findActiveUserOrThrow(String userId) {
        return userRepository.findByIdAndIsActiveTrueAndDeletedAtIsNull(userId)
                .orElseThrow(() -> {
                    log.warn("Active user not found");
                    return new AppException(
                            HttpStatus.NOT_FOUND,
                            "USER_NOT_FOUND",
                            "User not found."
                    );
                });
    }

    private String normalizeLogin(String login) {
        return login.trim().toLowerCase(Locale.ROOT);
    }

    private String normalizeOptionalText(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
