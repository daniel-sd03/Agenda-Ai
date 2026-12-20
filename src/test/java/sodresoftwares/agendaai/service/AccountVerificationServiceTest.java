package sodresoftwares.agendaai.service;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import sodresoftwares.agendaai.dto.ForgotPasswordDTO;
import sodresoftwares.agendaai.dto.ResetPasswordDTO;
import sodresoftwares.agendaai.dto.VerifyEmailDTO;
import sodresoftwares.agendaai.infra.exception.AppException;
import sodresoftwares.agendaai.infra.security.TokenService;
import sodresoftwares.agendaai.model.token.VerificationCodeType;
import sodresoftwares.agendaai.model.user.User;
import sodresoftwares.agendaai.model.user.UserRole;
import sodresoftwares.agendaai.repository.RefreshTokenRepository;
import sodresoftwares.agendaai.repository.UserRepository;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("AccountVerificationService Tests")
class AccountVerificationServiceTest {

    private static final String USER_ID = "user-123";
    private static final String LOGIN = "pro@agendaai.com";

    @Mock
    private UserRepository userRepository;

    @Mock
    private VerificationCodeService verificationCodeService;

    @Mock
    private LgpdConsentService lgpdConsentService;

    @Mock
    private TokenService tokenService;

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @InjectMocks
    private AccountVerificationService accountVerificationService;

    private User unverifiedUser;

    @BeforeEach
    void setUp() {
        unverifiedUser = User.builder()
                .id(USER_ID)
                .login(LOGIN)
                .name("Maria Silva")
                .password("$2a$10$oldPasswordHash")
                .role(UserRole.PROFESSIONAL)
                .isActive(true)
                .emailVerified(false)
                .build();
    }

    @AfterEach
    void tearDown() {
        MDC.clear();
    }

    @Test
    @DisplayName("Should verify email, persist emailVerified=true and return refreshed JWT")
    void shouldVerifyEmailAndReturnNewToken() {
        when(userRepository.findByIdAndIsActiveTrueAndDeletedAtIsNull(USER_ID))
                .thenReturn(Optional.of(unverifiedUser));
        when(userRepository.save(unverifiedUser)).thenReturn(unverifiedUser);
        when(lgpdConsentService.getLatestAcceptedVersion(USER_ID)).thenReturn(Optional.of("1.0"));
        when(tokenService.generateToken(unverifiedUser, "1.0")).thenReturn("verified-jwt-token");

        String token = accountVerificationService.verifyEmail(USER_ID, new VerifyEmailDTO("123456"));

        assertThat(token).isEqualTo("verified-jwt-token");
        assertThat(unverifiedUser.isEmailVerified()).isTrue();
        verify(verificationCodeService).verifyAndConsume(unverifiedUser, VerificationCodeType.EMAIL_VERIFICATION, "123456");
        verify(userRepository).save(unverifiedUser);
        verify(tokenService).generateToken(unverifiedUser, "1.0");
    }

    @Test
    @DisplayName("Should return refreshed JWT idempotently when email is already verified")
    void shouldReturnNewTokenIdempotentlyWhenAlreadyVerified() {
        unverifiedUser.setEmailVerified(true);
        when(userRepository.findByIdAndIsActiveTrueAndDeletedAtIsNull(USER_ID))
                .thenReturn(Optional.of(unverifiedUser));
        when(lgpdConsentService.getLatestAcceptedVersion(USER_ID)).thenReturn(Optional.of("1.0"));
        when(tokenService.generateToken(unverifiedUser, "1.0")).thenReturn("already-verified-jwt");

        String token = accountVerificationService.verifyEmail(USER_ID, new VerifyEmailDTO("123456"));

        assertThat(token).isEqualTo("already-verified-jwt");
        verifyNoInteractions(verificationCodeService);
        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("Should issue new EMAIL_VERIFICATION code on resendVerification for unverified user")
    void shouldResendVerificationCode() {
        when(userRepository.findByIdAndIsActiveTrueAndDeletedAtIsNull(USER_ID))
                .thenReturn(Optional.of(unverifiedUser));

        accountVerificationService.resendVerification(USER_ID);

        verify(verificationCodeService).issueCode(unverifiedUser, VerificationCodeType.EMAIL_VERIFICATION);
    }

    @Test
    @DisplayName("Should throw 400 EMAIL_ALREADY_VERIFIED on resendVerification when user is already verified")
    void shouldThrowWhenResendingForVerifiedUser() {
        unverifiedUser.setEmailVerified(true);
        when(userRepository.findByIdAndIsActiveTrueAndDeletedAtIsNull(USER_ID))
                .thenReturn(Optional.of(unverifiedUser));

        assertThatThrownBy(() -> accountVerificationService.resendVerification(USER_ID))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(appEx.getErrorCode()).isEqualTo("EMAIL_ALREADY_VERIFIED");
                });

        verifyNoInteractions(verificationCodeService);
    }

    @Test
    @DisplayName("Should normalize login and call issueCodeIfNotInCooldown on forgotPassword for active user")
    void shouldIssuePasswordResetCodeOnForgotPassword() {
        when(userRepository.findByLoginAndIsActiveTrueAndDeletedAtIsNull(LOGIN))
                .thenReturn(Optional.of(unverifiedUser));

        accountVerificationService.forgotPassword(new ForgotPasswordDTO("  PRO@AgendaAi.COM  "));

        verify(verificationCodeService).issueCodeIfNotInCooldown(unverifiedUser, VerificationCodeType.PASSWORD_RESET);
    }

    @Test
    @DisplayName("Should complete silently without throwing on forgotPassword when user does not exist (anti-enumeration)")
    void shouldCompleteSilentlyOnForgotPasswordForUnknownEmail() {
        when(userRepository.findByLoginAndIsActiveTrueAndDeletedAtIsNull("unknown@agendaai.com"))
                .thenReturn(Optional.empty());

        accountVerificationService.forgotPassword(new ForgotPasswordDTO("unknown@agendaai.com"));

        verifyNoInteractions(verificationCodeService);
    }

    @Test
    @DisplayName("Should reset password, mark emailVerified=true and revoke all active refresh tokens")
    void shouldResetPasswordVerifyEmailAndRevokeRefreshTokens() {
        ResetPasswordDTO dto = new ResetPasswordDTO("  PRO@AgendaAi.COM ", "654321", "NewStrongPass123", "NewStrongPass123");

        when(userRepository.findByLoginAndIsActiveTrueAndDeletedAtIsNull(LOGIN))
                .thenReturn(Optional.of(unverifiedUser));
        when(passwordEncoder.encode("NewStrongPass123")).thenReturn("$2a$10$newPasswordHash");
        when(refreshTokenRepository.revokeAllActiveByUserId(USER_ID)).thenReturn(3);

        accountVerificationService.resetPassword(dto);

        verify(verificationCodeService).verifyAndConsume(unverifiedUser, VerificationCodeType.PASSWORD_RESET, "654321");
        assertThat(unverifiedUser.getPassword()).isEqualTo("$2a$10$newPasswordHash");
        assertThat(unverifiedUser.isEmailVerified()).isTrue();
        assertThat(MDC.get("userId")).isEqualTo(USER_ID);
        verify(userRepository).save(unverifiedUser);
        verify(refreshTokenRepository).revokeAllActiveByUserId(USER_ID);
    }

    @Test
    @DisplayName("Should throw 400 PASSWORD_MISMATCH on resetPassword when confirmation does not match")
    void shouldThrowPasswordMismatchOnResetPassword() {
        ResetPasswordDTO dto = new ResetPasswordDTO(LOGIN, "654321", "NewStrongPass123", "DifferentPass456");

        assertThatThrownBy(() -> accountVerificationService.resetPassword(dto))
                .isInstanceOf(AppException.class)
                .hasMessage("Passwords do not match.")
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(appEx.getErrorCode()).isEqualTo("PASSWORD_MISMATCH");
                });

        verifyNoInteractions(userRepository, verificationCodeService, passwordEncoder, refreshTokenRepository);
    }

    @Test
    @DisplayName("Should throw generic 400 INVALID_VERIFICATION_CODE on resetPassword when user does not exist (anti-enumeration)")
    void shouldThrowGenericInvalidCodeWhenResetPasswordUserNotFound() {
        ResetPasswordDTO dto = new ResetPasswordDTO("ghost@agendaai.com", "654321", "NewStrongPass123", "NewStrongPass123");

        when(userRepository.findByLoginAndIsActiveTrueAndDeletedAtIsNull("ghost@agendaai.com"))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> accountVerificationService.resetPassword(dto))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(appEx.getErrorCode()).isEqualTo("INVALID_VERIFICATION_CODE");
                });

        verifyNoInteractions(verificationCodeService, passwordEncoder, refreshTokenRepository);
    }
}
