package sodresoftwares.agendaai.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import sodresoftwares.agendaai.infra.exception.AppException;
import sodresoftwares.agendaai.model.VerificationCodeCreatedEvent;
import sodresoftwares.agendaai.model.token.VerificationCode;
import sodresoftwares.agendaai.model.token.VerificationCodeType;
import sodresoftwares.agendaai.model.user.User;
import sodresoftwares.agendaai.model.user.UserRole;
import sodresoftwares.agendaai.repository.VerificationCodeRepository;

import java.lang.reflect.Method;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("VerificationCodeService Tests")
class VerificationCodeServiceTest {

    private static final String USER_ID = "user-123";
    private static final String USER_EMAIL = "pro@agendaai.com";

    @Mock
    private VerificationCodeRepository verificationCodeRepository;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @InjectMocks
    private VerificationCodeService verificationCodeService;

    private User testUser;

    @BeforeEach
    void setUp() {
        testUser = User.builder()
                .id(USER_ID)
                .login(USER_EMAIL)
                .name("Maria Silva")
                .role(UserRole.PROFESSIONAL)
                .build();
    }

    @Test
    @DisplayName("Should invalidate previous unused codes, store SHA-256 hash and publish 6-digit PIN event")
    void shouldIssueCodeSuccessfully() {
        when(verificationCodeRepository.findTopByUserIdAndTypeOrderByCreatedAtDesc(
                USER_ID, VerificationCodeType.EMAIL_VERIFICATION
        )).thenReturn(Optional.empty());

        verificationCodeService.issueCode(testUser, VerificationCodeType.EMAIL_VERIFICATION);

        ArgumentCaptor<VerificationCode> codeCaptor = ArgumentCaptor.forClass(VerificationCode.class);
        ArgumentCaptor<VerificationCodeCreatedEvent> eventCaptor =
                ArgumentCaptor.forClass(VerificationCodeCreatedEvent.class);

        var inOrder = inOrder(verificationCodeRepository, eventPublisher);
        inOrder.verify(verificationCodeRepository)
                .invalidateUnusedByUserIdAndType(USER_ID, VerificationCodeType.EMAIL_VERIFICATION);
        inOrder.verify(verificationCodeRepository).save(codeCaptor.capture());
        inOrder.verify(eventPublisher).publishEvent(eventCaptor.capture());

        VerificationCode saved = codeCaptor.getValue();
        VerificationCodeCreatedEvent event = eventCaptor.getValue();

        assertThat(event.email()).isEqualTo(USER_EMAIL);
        assertThat(event.type()).isEqualTo(VerificationCodeType.EMAIL_VERIFICATION);
        assertThat(event.rawCode()).matches("^\\d{6}$");

        assertThat(saved.getUser()).isEqualTo(testUser);
        assertThat(saved.getType()).isEqualTo(VerificationCodeType.EMAIL_VERIFICATION);
        assertThat(saved.getCodeHash()).hasSize(64);
        assertThat(saved.getCodeHash()).isNotEqualTo(event.rawCode());
        assertThat(saved.getCodeHash()).isEqualTo(
                verificationCodeService.hashCode(USER_ID, VerificationCodeType.EMAIL_VERIFICATION, event.rawCode())
        );
        assertThat(saved.getAttempts()).isZero();
        assertThat(saved.isUsed()).isFalse();
        assertThat(saved.getExpiresAt())
                .isAfter(Instant.now().plus(14, ChronoUnit.MINUTES))
                .isBefore(Instant.now().plus(16, ChronoUnit.MINUTES));
    }

    @Test
    @DisplayName("Should throw 429 VERIFICATION_CODE_COOLDOWN when requesting code within 60 seconds")
    void shouldBlockIssuanceDuringCooldown() {
        VerificationCode recentCode = VerificationCode.builder()
                .id("vc-recent")
                .user(testUser)
                .type(VerificationCodeType.EMAIL_VERIFICATION)
                .createdAt(Instant.now().minusSeconds(20))
                .build();

        when(verificationCodeRepository.findTopByUserIdAndTypeOrderByCreatedAtDesc(
                USER_ID, VerificationCodeType.EMAIL_VERIFICATION
        )).thenReturn(Optional.of(recentCode));

        assertThatThrownBy(() -> verificationCodeService.issueCode(testUser, VerificationCodeType.EMAIL_VERIFICATION))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
                    assertThat(appEx.getErrorCode()).isEqualTo("VERIFICATION_CODE_COOLDOWN");
                });

        verify(verificationCodeRepository, never()).invalidateUnusedByUserIdAndType(any(), any());
        verify(verificationCodeRepository, never()).save(any());
        verifyNoInteractions(eventPublisher);
    }

    @Test
    @DisplayName("Should allow issuance after 60-second cooldown has elapsed")
    void shouldAllowIssuanceAfterCooldownElapsed() {
        VerificationCode oldCode = VerificationCode.builder()
                .id("vc-old")
                .user(testUser)
                .type(VerificationCodeType.EMAIL_VERIFICATION)
                .createdAt(Instant.now().minusSeconds(65))
                .build();

        when(verificationCodeRepository.findTopByUserIdAndTypeOrderByCreatedAtDesc(
                USER_ID, VerificationCodeType.EMAIL_VERIFICATION
        )).thenReturn(Optional.of(oldCode));

        verificationCodeService.issueCode(testUser, VerificationCodeType.EMAIL_VERIFICATION);

        verify(verificationCodeRepository)
                .invalidateUnusedByUserIdAndType(USER_ID, VerificationCodeType.EMAIL_VERIFICATION);
        verify(verificationCodeRepository).save(any(VerificationCode.class));
        verify(eventPublisher).publishEvent(any(VerificationCodeCreatedEvent.class));
    }

    @Test
    @DisplayName("Should silently skip code issuance in issueCodeIfNotInCooldown during active cooldown")
    void shouldSilentlySkipDuringCooldownForForgotPassword() {
        VerificationCode recentCode = VerificationCode.builder()
                .id("vc-recent")
                .user(testUser)
                .type(VerificationCodeType.PASSWORD_RESET)
                .createdAt(Instant.now().minusSeconds(10))
                .build();

        when(verificationCodeRepository.findTopByUserIdAndTypeOrderByCreatedAtDesc(
                USER_ID, VerificationCodeType.PASSWORD_RESET
        )).thenReturn(Optional.of(recentCode));

        boolean issued = verificationCodeService.issueCodeIfNotInCooldown(
                testUser, VerificationCodeType.PASSWORD_RESET
        );

        assertThat(issued).isFalse();
        verify(verificationCodeRepository, never()).save(any());
        verifyNoInteractions(eventPublisher);
    }

    @Test
    @DisplayName("Should verify valid code and mark it as used")
    void shouldVerifyAndConsumeValidCode() {
        String rawCode = "482910";
        VerificationCode activeCode = VerificationCode.builder()
                .id("vc-1")
                .user(testUser)
                .type(VerificationCodeType.EMAIL_VERIFICATION)
                .codeHash(verificationCodeService.hashCode(USER_ID, VerificationCodeType.EMAIL_VERIFICATION, rawCode))
                .attempts(0)
                .expiresAt(Instant.now().plus(10, ChronoUnit.MINUTES))
                .used(false)
                .build();

        when(verificationCodeRepository.findTopByUserIdAndTypeAndUsedFalseOrderByCreatedAtDesc(
                USER_ID, VerificationCodeType.EMAIL_VERIFICATION
        )).thenReturn(Optional.of(activeCode));

        verificationCodeService.verifyAndConsume(testUser, VerificationCodeType.EMAIL_VERIFICATION, rawCode);

        assertThat(activeCode.isUsed()).isTrue();
        assertThat(activeCode.getAttempts()).isZero();
        verify(verificationCodeRepository).save(activeCode);
    }

    @Test
    @DisplayName("Should increment and persist attempts on invalid code without marking used before 5th attempt")
    void shouldIncrementAndPersistAttemptsOnInvalidCode() {
        VerificationCode activeCode = VerificationCode.builder()
                .id("vc-1")
                .user(testUser)
                .type(VerificationCodeType.EMAIL_VERIFICATION)
                .codeHash(verificationCodeService.hashCode(USER_ID, VerificationCodeType.EMAIL_VERIFICATION, "111111"))
                .attempts(2)
                .expiresAt(Instant.now().plus(10, ChronoUnit.MINUTES))
                .used(false)
                .build();

        when(verificationCodeRepository.findTopByUserIdAndTypeAndUsedFalseOrderByCreatedAtDesc(
                USER_ID, VerificationCodeType.EMAIL_VERIFICATION
        )).thenReturn(Optional.of(activeCode));

        assertThatThrownBy(() -> verificationCodeService.verifyAndConsume(
                testUser, VerificationCodeType.EMAIL_VERIFICATION, "999999"
        ))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(appEx.getErrorCode()).isEqualTo("INVALID_VERIFICATION_CODE");
                });

        assertThat(activeCode.getAttempts()).isEqualTo(3);
        assertThat(activeCode.isUsed()).isFalse();
        verify(verificationCodeRepository).save(activeCode);
    }

    @Test
    @DisplayName("Should mark code used and throw 400 CODE_MAX_ATTEMPTS_EXCEEDED on 5th failed attempt")
    void shouldInvalidateCodeAndBlockOnFifthFailedAttempt() {
        VerificationCode activeCode = VerificationCode.builder()
                .id("vc-1")
                .user(testUser)
                .type(VerificationCodeType.PASSWORD_RESET)
                .codeHash(verificationCodeService.hashCode(USER_ID, VerificationCodeType.PASSWORD_RESET, "111111"))
                .attempts(4)
                .expiresAt(Instant.now().plus(10, ChronoUnit.MINUTES))
                .used(false)
                .build();

        when(verificationCodeRepository.findTopByUserIdAndTypeAndUsedFalseOrderByCreatedAtDesc(
                USER_ID, VerificationCodeType.PASSWORD_RESET
        )).thenReturn(Optional.of(activeCode));

        assertThatThrownBy(() -> verificationCodeService.verifyAndConsume(
                testUser, VerificationCodeType.PASSWORD_RESET, "000000"
        ))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(appEx.getErrorCode()).isEqualTo("CODE_MAX_ATTEMPTS_EXCEEDED");
                });

        assertThat(activeCode.getAttempts()).isEqualTo(5);
        assertThat(activeCode.isUsed()).isTrue();
        verify(verificationCodeRepository).save(activeCode);
    }

    @Test
    @DisplayName("Should mark expired code as used and throw 400 INVALID_VERIFICATION_CODE")
    void shouldRejectExpiredCode() {
        VerificationCode expiredCode = VerificationCode.builder()
                .id("vc-exp")
                .user(testUser)
                .type(VerificationCodeType.EMAIL_VERIFICATION)
                .codeHash(verificationCodeService.hashCode(USER_ID, VerificationCodeType.EMAIL_VERIFICATION, "123456"))
                .attempts(0)
                .expiresAt(Instant.now().minusSeconds(30))
                .used(false)
                .build();

        when(verificationCodeRepository.findTopByUserIdAndTypeAndUsedFalseOrderByCreatedAtDesc(
                USER_ID, VerificationCodeType.EMAIL_VERIFICATION
        )).thenReturn(Optional.of(expiredCode));

        assertThatThrownBy(() -> verificationCodeService.verifyAndConsume(
                testUser, VerificationCodeType.EMAIL_VERIFICATION, "123456"
        ))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(appEx.getErrorCode()).isEqualTo("INVALID_VERIFICATION_CODE");
                });

        assertThat(expiredCode.isUsed()).isTrue();
        verify(verificationCodeRepository).save(expiredCode);
    }

    @Test
    @DisplayName("Should declare @Transactional(noRollbackFor = AppException.class) on verifyAndConsume")
    void shouldDeclareNoRollbackForAppExceptionOnVerifyAndConsume() throws NoSuchMethodException {
        Method method = VerificationCodeService.class.getMethod(
                "verifyAndConsume", User.class, VerificationCodeType.class, String.class
        );
        Transactional annotation = method.getAnnotation(Transactional.class);

        assertThat(annotation).isNotNull();
        assertThat(annotation.noRollbackFor()).contains(AppException.class);
    }
}
