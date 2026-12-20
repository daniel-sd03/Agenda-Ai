package sodresoftwares.agendaai.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sodresoftwares.agendaai.dto.ForgotPasswordDTO;
import sodresoftwares.agendaai.dto.ResetPasswordDTO;
import sodresoftwares.agendaai.dto.VerifyEmailDTO;
import sodresoftwares.agendaai.infra.exception.AppException;
import sodresoftwares.agendaai.infra.security.TokenService;
import sodresoftwares.agendaai.model.token.VerificationCodeType;
import sodresoftwares.agendaai.model.user.User;
import sodresoftwares.agendaai.repository.RefreshTokenRepository;
import sodresoftwares.agendaai.repository.UserRepository;

import java.util.Locale;

@Service
@Slf4j
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AccountVerificationService {

    private final UserRepository userRepository;
    private final VerificationCodeService verificationCodeService;
    private final LgpdConsentService lgpdConsentService;
    private final TokenService tokenService;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;

    @Transactional(noRollbackFor = AppException.class)
    public String verifyEmail(String userId, VerifyEmailDTO data) {
        User user = findActiveUserByIdOrThrow(userId);

        if (user.isEmailVerified()) {
            log.info("Email verification requested for already verified account");
            String lgpdVersion = lgpdConsentService.getLatestAcceptedVersion(user.getId()).orElse(null);
            return tokenService.generateToken(user, lgpdVersion);
        }

        verificationCodeService.verifyAndConsume(user, VerificationCodeType.EMAIL_VERIFICATION, data.code());

        user.setEmailVerified(true);
        User savedUser = userRepository.save(user);
        log.info("Email verified successfully");

        String lgpdVersion = lgpdConsentService.getLatestAcceptedVersion(savedUser.getId()).orElse(null);
        return tokenService.generateToken(savedUser, lgpdVersion);
    }

    @Transactional
    public void resendVerification(String userId) {
        User user = findActiveUserByIdOrThrow(userId);

        if (user.isEmailVerified()) {
            log.warn("Resend verification rejected: email already verified");
            throw new AppException(
                    HttpStatus.BAD_REQUEST,
                    "EMAIL_ALREADY_VERIFIED",
                    "Email is already verified."
            );
        }

        verificationCodeService.issueCode(user, VerificationCodeType.EMAIL_VERIFICATION);
    }

    @Transactional
    public void forgotPassword(ForgotPasswordDTO data) {
        String normalizedLogin = normalizeLogin(data.login());
        userRepository.findByLoginAndIsActiveTrueAndDeletedAtIsNull(normalizedLogin)
                .ifPresent(user -> {
                    MDC.put("userId", user.getId());
                    verificationCodeService.issueCodeIfNotInCooldown(
                            user,
                            VerificationCodeType.PASSWORD_RESET
                    );
                });
    }

    @Transactional(noRollbackFor = AppException.class)
    public void resetPassword(ResetPasswordDTO data) {
        if (!data.newPassword().equals(data.confirmPassword())) {
            log.warn("Password reset rejected: passwords do not match");
            throw new AppException(
                    HttpStatus.BAD_REQUEST,
                    "PASSWORD_MISMATCH",
                    "Passwords do not match."
            );
        }

        String normalizedLogin = normalizeLogin(data.login());
        User user = userRepository.findByLoginAndIsActiveTrueAndDeletedAtIsNull(normalizedLogin)
                .orElseThrow(() -> {
                    log.warn("Password reset failed: active user not found for provided login");
                    return new AppException(
                            HttpStatus.BAD_REQUEST,
                            "INVALID_VERIFICATION_CODE",
                            "Invalid or expired verification code."
                    );
                });

        MDC.put("userId", user.getId());
        verificationCodeService.verifyAndConsume(user, VerificationCodeType.PASSWORD_RESET, data.code());

        user.setPassword(passwordEncoder.encode(data.newPassword()));
        if (!user.isEmailVerified()) {
            user.setEmailVerified(true);
        }
        userRepository.save(user);

        int revokedCount = refreshTokenRepository.revokeAllActiveByUserId(user.getId());
        log.info("Password reset completed and revokedRefreshTokens={}", revokedCount);
    }

    private User findActiveUserByIdOrThrow(String userId) {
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
}
