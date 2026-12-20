package sodresoftwares.agendaai.service;

import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.crypto.password.PasswordEncoder;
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

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("UserService Tests")
class UserServiceTest {

    private static final String USER_ID = "user-123";
    private static final String NORMALIZED_LOGIN = "pro@agendaai.com";
    private static final String RAW_PASSWORD = "StrongPassword123";
    private static final String ENCODED_PASSWORD = "$2a$10$encodedPasswordHash";
    private static final Instant CREATED_AT = Instant.parse("2026-12-19T12:00:00Z");

    @Mock
    private UserRepository userRepository;

    @Mock
    private LgpdConsentService lgpdConsentService;

    @Mock
    private VerificationCodeService verificationCodeService;

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @Mock
    private TokenService tokenService;

    @Mock
    private PasswordEncoder passwordEncoder;

    private UserService userService;
    private HttpServletRequest request;

    @BeforeEach
    void setUp() {
        userService = new UserService(
                userRepository,
                lgpdConsentService,
                verificationCodeService,
                refreshTokenRepository,
                tokenService,
                passwordEncoder,
                new UserMapper()
        );
        request = new MockHttpServletRequest();
    }

    @AfterEach
    void tearDown() {
        MDC.clear();
    }

    // ==================== REGISTER TESTS ====================

    @Test
    @DisplayName("Should register professional user with normalized login, record LGPD consent and issue verification code")
    void shouldRegisterProfessionalUserRecordConsentAndIssueVerificationCode() {
        UserRegisterDTO dto = new UserRegisterDTO(
                "  Maria Silva  ",
                "  Pro@AgendaAi.COM  ",
                RAW_PASSWORD,
                RAW_PASSWORD,
                "  11999998888  "
        );

        when(userRepository.existsByLogin(NORMALIZED_LOGIN)).thenReturn(false);
        when(passwordEncoder.encode(RAW_PASSWORD)).thenReturn(ENCODED_PASSWORD);
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User user = invocation.getArgument(0);
            user.setId(USER_ID);
            user.setCreatedAt(CREATED_AT);
            return user;
        });
        when(lgpdConsentService.registerConsentForNewUser(any(User.class), eq(request))).thenReturn("1.0");

        UserResponseDTO response = userService.registerProfessional(dto, request);

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        var inOrder = inOrder(userRepository, lgpdConsentService, verificationCodeService);
        inOrder.verify(userRepository).save(userCaptor.capture());
        inOrder.verify(lgpdConsentService).registerConsentForNewUser(userCaptor.getValue(), request);
        inOrder.verify(verificationCodeService).issueCode(userCaptor.getValue(), VerificationCodeType.EMAIL_VERIFICATION);
        verify(lgpdConsentService, never()).getLatestAcceptedVersion(any());

        User persisted = userCaptor.getValue();
        assertThat(persisted.getLogin()).isEqualTo(NORMALIZED_LOGIN);
        assertThat(persisted.getPassword()).isEqualTo(ENCODED_PASSWORD);
        assertThat(persisted.getName()).isEqualTo("Maria Silva");
        assertThat(persisted.getPhone()).isEqualTo("11999998888");
        assertThat(persisted.getRole()).isEqualTo(UserRole.PROFESSIONAL);
        assertThat(persisted.isActive()).isTrue();
        assertThat(persisted.isEmailVerified()).isFalse();
        assertThat(persisted.isTutorialCompleted()).isFalse();
        assertThat(persisted.isEnabled()).isTrue();

        assertThat(response.id()).isEqualTo(USER_ID);
        assertThat(response.login()).isEqualTo(NORMALIZED_LOGIN);
        assertThat(response.name()).isEqualTo("Maria Silva");
        assertThat(response.phone()).isEqualTo("11999998888");
        assertThat(response.role()).isEqualTo(UserRole.PROFESSIONAL);
        assertThat(response.emailVerified()).isFalse();
        assertThat(response.tutorialCompleted()).isFalse();
        assertThat(response.lgpdAccepted()).isTrue();
        assertThat(response.acceptedLgpdVersion()).isEqualTo("1.0");
        assertThat(response.createdAt()).isEqualTo(CREATED_AT);
        assertThat(MDC.get("userId")).isEqualTo(USER_ID);
    }

    @Test
    @DisplayName("Should throw 400 PASSWORD_MISMATCH when registration password and confirmation do not match")
    void shouldThrowPasswordMismatchOnRegister() {
        UserRegisterDTO dto = new UserRegisterDTO(
                "Maria Silva",
                NORMALIZED_LOGIN,
                RAW_PASSWORD,
                "DifferentPass123",
                null
        );

        assertThatThrownBy(() -> userService.registerProfessional(dto, request))
                .isInstanceOf(AppException.class)
                .hasMessage("Passwords do not match.")
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(appEx.getErrorCode()).isEqualTo("PASSWORD_MISMATCH");
                });

        verifyNoInteractions(userRepository, passwordEncoder, lgpdConsentService, verificationCodeService);
    }

    @Test
    @DisplayName("Should throw 409 USER_ALREADY_EXISTS when registering duplicate normalized email")
    void shouldThrowConflictWhenEmailAlreadyExists() {
        UserRegisterDTO dto = new UserRegisterDTO(
                "Maria Silva",
                "  PRO@AGENDAAI.COM ",
                RAW_PASSWORD,
                RAW_PASSWORD,
                null
        );

        when(userRepository.existsByLogin(NORMALIZED_LOGIN)).thenReturn(true);

        assertThatThrownBy(() -> userService.registerProfessional(dto, request))
                .isInstanceOf(AppException.class)
                .hasMessage("User already exists")
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(appEx.getErrorCode()).isEqualTo("USER_ALREADY_EXISTS");
                });

        verify(passwordEncoder, never()).encode(any());
        verify(userRepository, never()).save(any());
        verifyNoInteractions(lgpdConsentService, verificationCodeService);
    }

    // ==================== GET CURRENT USER TESTS ====================

    @Test
    @DisplayName("Should return current authenticated user profile with LGPD acceptance status")
    void shouldGetCurrentUserSuccessfully() {
        User activeUser = buildActiveUser();
        when(userRepository.findByIdAndIsActiveTrueAndDeletedAtIsNull(USER_ID))
                .thenReturn(Optional.of(activeUser));
        when(lgpdConsentService.getLatestAcceptedVersion(USER_ID)).thenReturn(Optional.of("1.0"));
        when(lgpdConsentService.isCurrentVersion("1.0")).thenReturn(true);

        UserResponseDTO response = userService.getCurrentUser(USER_ID);

        assertThat(response.id()).isEqualTo(USER_ID);
        assertThat(response.login()).isEqualTo(NORMALIZED_LOGIN);
        assertThat(response.name()).isEqualTo("Maria Silva");
        assertThat(response.phone()).isEqualTo("11999998888");
        assertThat(response.role()).isEqualTo(UserRole.PROFESSIONAL);
        assertThat(response.emailVerified()).isFalse();
        assertThat(response.tutorialCompleted()).isFalse();
        assertThat(response.lgpdAccepted()).isTrue();
        assertThat(response.acceptedLgpdVersion()).isEqualTo("1.0");
        assertThat(response.createdAt()).isEqualTo(CREATED_AT);
    }

    @Test
    @DisplayName("Should report lgpdAccepted=false when user accepted outdated LGPD version")
    void shouldReportOutdatedLgpdVersionInCurrentUser() {
        User activeUser = buildActiveUser();
        when(userRepository.findByIdAndIsActiveTrueAndDeletedAtIsNull(USER_ID))
                .thenReturn(Optional.of(activeUser));
        when(lgpdConsentService.getLatestAcceptedVersion(USER_ID)).thenReturn(Optional.of("1.0"));
        when(lgpdConsentService.isCurrentVersion("1.0")).thenReturn(false);

        UserResponseDTO response = userService.getCurrentUser(USER_ID);

        assertThat(response.lgpdAccepted()).isFalse();
        assertThat(response.acceptedLgpdVersion()).isEqualTo("1.0");
    }

    @Test
    @DisplayName("Should throw 404 USER_NOT_FOUND when current user does not exist or is inactive")
    void shouldThrowNotFoundWhenCurrentUserNotFound() {
        when(userRepository.findByIdAndIsActiveTrueAndDeletedAtIsNull(USER_ID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.getCurrentUser(USER_ID))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
                    assertThat(appEx.getErrorCode()).isEqualTo("USER_NOT_FOUND");
                });
    }

    // ==================== UPDATE CURRENT USER TESTS ====================

    @Test
    @DisplayName("Should partially update only provided non-null fields")
    void shouldPartiallyUpdateOnlySentFields() {
        User activeUser = buildActiveUser();
        when(userRepository.findByIdAndIsActiveTrueAndDeletedAtIsNull(USER_ID))
                .thenReturn(Optional.of(activeUser));
        when(userRepository.save(activeUser)).thenReturn(activeUser);
        when(lgpdConsentService.getLatestAcceptedVersion(USER_ID)).thenReturn(Optional.of("1.0"));
        when(lgpdConsentService.isCurrentVersion("1.0")).thenReturn(true);

        UserUpdateDTO updateDTO = new UserUpdateDTO("  Maria Oliveira  ", null, true);

        UserResponseDTO response = userService.updateCurrentUser(USER_ID, updateDTO);

        assertThat(activeUser.getName()).isEqualTo("Maria Oliveira");
        assertThat(activeUser.getPhone()).isEqualTo("11999998888");
        assertThat(activeUser.isTutorialCompleted()).isTrue();
        assertThat(activeUser.getLogin()).isEqualTo(NORMALIZED_LOGIN);
        assertThat(activeUser.getPassword()).isEqualTo(ENCODED_PASSWORD);
        assertThat(activeUser.getRole()).isEqualTo(UserRole.PROFESSIONAL);
        assertThat(activeUser.isEmailVerified()).isFalse();

        assertThat(response.name()).isEqualTo("Maria Oliveira");
        assertThat(response.phone()).isEqualTo("11999998888");
        assertThat(response.tutorialCompleted()).isTrue();
        assertThat(response.lgpdAccepted()).isTrue();
        assertThat(response.acceptedLgpdVersion()).isEqualTo("1.0");
        verify(userRepository).save(activeUser);
    }

    @Test
    @DisplayName("Should update only phone without changing name or tutorialCompleted")
    void shouldUpdateOnlyPhoneWhenOnlyPhoneIsSent() {
        User activeUser = buildActiveUser();
        when(userRepository.findByIdAndIsActiveTrueAndDeletedAtIsNull(USER_ID))
                .thenReturn(Optional.of(activeUser));
        when(userRepository.save(activeUser)).thenReturn(activeUser);
        when(lgpdConsentService.getLatestAcceptedVersion(USER_ID)).thenReturn(Optional.empty());
        when(lgpdConsentService.isCurrentVersion(null)).thenReturn(false);

        UserUpdateDTO updateDTO = new UserUpdateDTO(null, "  11988887777  ", null);

        UserResponseDTO response = userService.updateCurrentUser(USER_ID, updateDTO);

        assertThat(response.name()).isEqualTo("Maria Silva");
        assertThat(response.phone()).isEqualTo("11988887777");
        assertThat(response.tutorialCompleted()).isFalse();
        assertThat(response.lgpdAccepted()).isFalse();
        assertThat(response.acceptedLgpdVersion()).isNull();
        verify(userRepository).save(activeUser);
    }

    @Test
    @DisplayName("Should throw 400 INVALID_USER_NAME when updating with blank name")
    void shouldThrowBadRequestWhenUpdatingWithBlankName() {
        User activeUser = buildActiveUser();
        when(userRepository.findByIdAndIsActiveTrueAndDeletedAtIsNull(USER_ID))
                .thenReturn(Optional.of(activeUser));

        UserUpdateDTO blankNameDTO = new UserUpdateDTO("   ", "11988887777", true);

        assertThatThrownBy(() -> userService.updateCurrentUser(USER_ID, blankNameDTO))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(appEx.getErrorCode()).isEqualTo("INVALID_USER_NAME");
                });

        verify(userRepository, never()).save(any());
    }

    // ==================== CHANGE PASSWORD TESTS ====================

    @Test
    @DisplayName("Should change password and revoke all active refresh tokens")
    void shouldChangePasswordAndRevokeAllRefreshTokens() {
        User activeUser = buildActiveUser();
        ChangePasswordDTO dto = new ChangePasswordDTO(RAW_PASSWORD, "NewStrongPass456", "NewStrongPass456");

        when(userRepository.findByIdAndIsActiveTrueAndDeletedAtIsNull(USER_ID))
                .thenReturn(Optional.of(activeUser));
        when(passwordEncoder.matches(RAW_PASSWORD, ENCODED_PASSWORD)).thenReturn(true);
        when(passwordEncoder.matches("NewStrongPass456", ENCODED_PASSWORD)).thenReturn(false);
        when(passwordEncoder.encode("NewStrongPass456")).thenReturn("$2a$10$newEncodedPassword");
        when(refreshTokenRepository.revokeAllActiveByUserId(USER_ID)).thenReturn(2);

        userService.changePassword(USER_ID, dto);

        assertThat(activeUser.getPassword()).isEqualTo("$2a$10$newEncodedPassword");
        verify(userRepository).save(activeUser);
        verify(refreshTokenRepository).revokeAllActiveByUserId(USER_ID);
    }

    @Test
    @DisplayName("Should throw 400 PASSWORD_MISMATCH when changing password with mismatched confirmation")
    void shouldThrowPasswordMismatchOnChangePassword() {
        ChangePasswordDTO dto = new ChangePasswordDTO(RAW_PASSWORD, "NewStrongPass456", "OtherStrongPass789");

        assertThatThrownBy(() -> userService.changePassword(USER_ID, dto))
                .isInstanceOf(AppException.class)
                .hasMessage("Passwords do not match.")
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(appEx.getErrorCode()).isEqualTo("PASSWORD_MISMATCH");
                });

        verifyNoInteractions(userRepository, passwordEncoder, refreshTokenRepository);
    }

    @Test
    @DisplayName("Should throw 400 INVALID_CURRENT_PASSWORD when current password does not match")
    void shouldThrowBadRequestWhenCurrentPasswordIsIncorrect() {
        User activeUser = buildActiveUser();
        ChangePasswordDTO dto = new ChangePasswordDTO("WrongCurrentPass", "NewStrongPass456", "NewStrongPass456");

        when(userRepository.findByIdAndIsActiveTrueAndDeletedAtIsNull(USER_ID))
                .thenReturn(Optional.of(activeUser));
        when(passwordEncoder.matches("WrongCurrentPass", ENCODED_PASSWORD)).thenReturn(false);

        assertThatThrownBy(() -> userService.changePassword(USER_ID, dto))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(appEx.getErrorCode()).isEqualTo("INVALID_CURRENT_PASSWORD");
                });

        verify(userRepository, never()).save(any());
        verifyNoInteractions(refreshTokenRepository);
    }

    @Test
    @DisplayName("Should throw 400 SAME_PASSWORD when new password equals current password")
    void shouldThrowBadRequestWhenNewPasswordMatchesCurrentPassword() {
        User activeUser = buildActiveUser();
        ChangePasswordDTO dto = new ChangePasswordDTO(RAW_PASSWORD, RAW_PASSWORD, RAW_PASSWORD);

        when(userRepository.findByIdAndIsActiveTrueAndDeletedAtIsNull(USER_ID))
                .thenReturn(Optional.of(activeUser));
        when(passwordEncoder.matches(RAW_PASSWORD, ENCODED_PASSWORD)).thenReturn(true);

        assertThatThrownBy(() -> userService.changePassword(USER_ID, dto))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(appEx.getErrorCode()).isEqualTo("SAME_PASSWORD");
                });

        verify(userRepository, never()).save(any());
        verifyNoInteractions(refreshTokenRepository);
    }

    // ==================== ACCEPT LGPD CONSENT TESTS ====================

    @Test
    @DisplayName("Should accept current LGPD terms idempotently and return refreshed JWT")
    void shouldAcceptLgpdConsentAndReturnNewToken() {
        User activeUser = buildActiveUser();
        when(userRepository.findByIdAndIsActiveTrueAndDeletedAtIsNull(USER_ID))
                .thenReturn(Optional.of(activeUser));
        when(lgpdConsentService.acceptCurrentTerms(activeUser, request)).thenReturn("2.0");
        when(tokenService.generateToken(activeUser, "2.0")).thenReturn("lgpd-updated-jwt");

        String token = userService.acceptLgpdConsent(USER_ID, request);

        assertThat(token).isEqualTo("lgpd-updated-jwt");
        verify(lgpdConsentService).acceptCurrentTerms(activeUser, request);
        verify(tokenService).generateToken(activeUser, "2.0");
    }

    @Test
    @DisplayName("Should throw 404 USER_NOT_FOUND when accepting LGPD consent for missing user")
    void shouldThrowNotFoundWhenAcceptingLgpdForMissingUser() {
        when(userRepository.findByIdAndIsActiveTrueAndDeletedAtIsNull(USER_ID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.acceptLgpdConsent(USER_ID, request))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
                    assertThat(appEx.getErrorCode()).isEqualTo("USER_NOT_FOUND");
                });

        verifyNoInteractions(lgpdConsentService, tokenService);
    }

    @Test
    @DisplayName("Should evaluate User.isEnabled() as true only when active and not soft-deleted")
    void shouldEvaluateUserEnabledCorrectly() {
        User active = buildActiveUser();
        User inactive = User.builder().id("2").isActive(false).deletedAt(null).build();
        User softDeleted = User.builder().id("3").isActive(true).deletedAt(Instant.now()).build();

        assertThat(active.isEnabled()).isTrue();
        assertThat(inactive.isEnabled()).isFalse();
        assertThat(softDeleted.isEnabled()).isFalse();
    }

    private User buildActiveUser() {
        return User.builder()
                .id(USER_ID)
                .login(NORMALIZED_LOGIN)
                .password(ENCODED_PASSWORD)
                .name("Maria Silva")
                .phone("11999998888")
                .role(UserRole.PROFESSIONAL)
                .isActive(true)
                .emailVerified(false)
                .tutorialCompleted(false)
                .createdAt(CREATED_AT)
                .build();
    }
}
