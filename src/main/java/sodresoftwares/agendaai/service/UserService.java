package sodresoftwares.agendaai.service;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sodresoftwares.agendaai.dto.UserRegisterDTO;
import sodresoftwares.agendaai.dto.UserResponseDTO;
import sodresoftwares.agendaai.dto.UserUpdateDTO;
import sodresoftwares.agendaai.infra.exception.AppException;
import sodresoftwares.agendaai.mapper.UserMapper;
import sodresoftwares.agendaai.model.user.User;
import sodresoftwares.agendaai.model.user.UserRole;
import sodresoftwares.agendaai.repository.UserRepository;

import java.util.Locale;

@Service
@Slf4j
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UserService {

    private final UserRepository userRepository;
    private final LgpdConsentService lgpdConsentService;
    private final PasswordEncoder passwordEncoder;
    private final UserMapper userMapper;

    @Transactional
    public UserResponseDTO registerProfessional(UserRegisterDTO data, HttpServletRequest request) {
        return createUser(data, UserRole.PROFESSIONAL, request);
    }

    public UserResponseDTO getCurrentUser(String userId) {
        User user = findActiveUserOrThrow(userId);
        return userMapper.toResponseDTO(user);
    }

    @Transactional
    public UserResponseDTO updateCurrentUser(String userId, UserUpdateDTO data) {
        User user = findActiveUserOrThrow(userId);

        if (data.name() != null) {
            if (data.name().isBlank()) {
                log.warn("Profile update rejected for userId={}: blank name", userId);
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
        log.info("Updated profile for userId={}", updatedUser.getId());

        return userMapper.toResponseDTO(updatedUser);
    }

    private UserResponseDTO createUser(UserRegisterDTO data, UserRole role, HttpServletRequest request) {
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
        log.info("Registered userId={} with role {}", savedUser.getId(), savedUser.getRole());

        lgpdConsentService.registerConsentForNewUser(savedUser, request);

        return userMapper.toResponseDTO(savedUser);
    }

    private User findActiveUserOrThrow(String userId) {
        return userRepository.findByIdAndIsActiveTrueAndDeletedAtIsNull(userId)
                .orElseThrow(() -> {
                    log.warn("Active user not found for userId={}", userId);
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
