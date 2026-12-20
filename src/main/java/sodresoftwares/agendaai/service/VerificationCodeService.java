package sodresoftwares.agendaai.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sodresoftwares.agendaai.infra.exception.AppException;
import sodresoftwares.agendaai.model.VerificationCodeCreatedEvent;
import sodresoftwares.agendaai.model.token.VerificationCode;
import sodresoftwares.agendaai.model.token.VerificationCodeType;
import sodresoftwares.agendaai.model.user.User;
import sodresoftwares.agendaai.repository.VerificationCodeRepository;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.Optional;

@Service
@Slf4j
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class VerificationCodeService {

    static final int CODE_EXPIRATION_MINUTES = 15;
    static final int MAX_ATTEMPTS = 5;
    static final long COOLDOWN_SECONDS = 60L;

    private static final int PIN_BOUND = 1_000_000;
    private static final String HASH_ALGORITHM = "SHA-256";
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final VerificationCodeRepository verificationCodeRepository;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional
    public void issueCode(User user, VerificationCodeType type) {
        if (isWithinCooldown(user.getId(), type)) {
            log.warn("Verification code issuance blocked by cooldown for type={}", type);
            throw new AppException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "VERIFICATION_CODE_COOLDOWN",
                    "Please wait before requesting a new verification code."
            );
        }

        createAndPublishCode(user, type);
    }

    @Transactional
    public boolean issueCodeIfNotInCooldown(User user, VerificationCodeType type) {
        if (isWithinCooldown(user.getId(), type)) {
            log.info("Skipped {} code issuance due to active cooldown", type);
            return false;
        }

        createAndPublishCode(user, type);
        return true;
    }

    @Transactional(noRollbackFor = AppException.class)
    public void verifyAndConsume(User user, VerificationCodeType type, String rawCode) {
        if (rawCode == null || rawCode.isBlank()) {
            throw invalidCodeException();
        }

        VerificationCode verificationCode = verificationCodeRepository
                .findTopByUserIdAndTypeAndUsedFalseOrderByCreatedAtDesc(user.getId(), type)
                .orElseThrow(() -> {
                    log.warn("Verification failed: no active {} code found", type);
                    return invalidCodeException();
                });

        Instant now = Instant.now();
        if (!verificationCode.getExpiresAt().isAfter(now)) {
            verificationCode.setUsed(true);
            verificationCodeRepository.save(verificationCode);
            log.warn("Verification failed: {} code expired", type);
            throw invalidCodeException();
        }

        if (verificationCode.getAttempts() >= MAX_ATTEMPTS) {
            verificationCode.setUsed(true);
            verificationCodeRepository.save(verificationCode);
            log.warn("Verification blocked: max attempts already reached for type={}", type);
            throw maxAttemptsExceededException();
        }

        String providedHash = hashCode(user.getId(), type, rawCode.trim());
        boolean matches = MessageDigest.isEqual(
                verificationCode.getCodeHash().getBytes(StandardCharsets.UTF_8),
                providedHash.getBytes(StandardCharsets.UTF_8)
        );

        if (!matches) {
            int updatedAttempts = verificationCode.getAttempts() + 1;
            verificationCode.setAttempts(updatedAttempts);
            if (updatedAttempts >= MAX_ATTEMPTS) {
                verificationCode.setUsed(true);
                verificationCodeRepository.save(verificationCode);
                log.warn("Verification code invalidated after {} failed attempts for type={}", updatedAttempts, type);
                throw maxAttemptsExceededException();
            }

            verificationCodeRepository.save(verificationCode);
            log.warn("Invalid {} code attempt {}/{}", type, updatedAttempts, MAX_ATTEMPTS);
            throw invalidCodeException();
        }

        verificationCode.setUsed(true);
        verificationCodeRepository.save(verificationCode);
        log.info("Verified and consumed {} code", type);
    }

    String hashCode(String userId, VerificationCodeType type, String rawCode) {
        try {
            MessageDigest digest = MessageDigest.getInstance(HASH_ALGORITHM);
            String payload = userId + ":" + type.name() + ":" + rawCode;
            byte[] hashedBytes = digest.digest(payload.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashedBytes);
        } catch (NoSuchAlgorithmException ex) {
            log.error("Hashing algorithm {} is not available", HASH_ALGORITHM, ex);
            throw new AppException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "CODE_HASHING_ERROR",
                    "Error while processing verification code."
            );
        }
    }

    private void createAndPublishCode(User user, VerificationCodeType type) {
        verificationCodeRepository.invalidateUnusedByUserIdAndType(user.getId(), type);

        String rawCode = generateSixDigitPin();
        VerificationCode verificationCode = VerificationCode.builder()
                .user(user)
                .type(type)
                .codeHash(hashCode(user.getId(), type, rawCode))
                .attempts(0)
                .expiresAt(Instant.now().plus(CODE_EXPIRATION_MINUTES, ChronoUnit.MINUTES))
                .used(false)
                .build();

        verificationCodeRepository.save(verificationCode);
        log.info("Issued {} code", type);

        eventPublisher.publishEvent(new VerificationCodeCreatedEvent(user.getLogin(), type, rawCode));
    }

    private boolean isWithinCooldown(String userId, VerificationCodeType type) {
        Optional<VerificationCode> latestCode = verificationCodeRepository
                .findTopByUserIdAndTypeOrderByCreatedAtDesc(userId, type);

        if (latestCode.isEmpty() || latestCode.get().getCreatedAt() == null) {
            return false;
        }

        Instant cooldownEndsAt = latestCode.get().getCreatedAt().plusSeconds(COOLDOWN_SECONDS);
        return cooldownEndsAt.isAfter(Instant.now());
    }

    private String generateSixDigitPin() {
        return String.format("%06d", SECURE_RANDOM.nextInt(PIN_BOUND));
    }

    private AppException invalidCodeException() {
        return new AppException(
                HttpStatus.BAD_REQUEST,
                "INVALID_VERIFICATION_CODE",
                "Invalid or expired verification code."
        );
    }

    private AppException maxAttemptsExceededException() {
        return new AppException(
                HttpStatus.BAD_REQUEST,
                "CODE_MAX_ATTEMPTS_EXCEEDED",
                "Maximum verification attempts exceeded. Please request a new code."
        );
    }
}
