package sodresoftwares.agendaai.service;

import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sodresoftwares.agendaai.model.user.LgpdConsent;
import sodresoftwares.agendaai.model.user.User;
import sodresoftwares.agendaai.repository.LgpdConsentRepository;

import java.util.Optional;

@Service
@Slf4j
@Transactional(readOnly = true)
public class LgpdConsentService {

    private static final String HEADER_CF_CONNECTING_IP = "CF-Connecting-IP";
    private static final String HEADER_X_FORWARDED_FOR = "X-Forwarded-For";
    private static final int MAX_IP_ADDRESS_LENGTH = 45;

    private final LgpdConsentRepository lgpdConsentRepository;
    private final String currentLgpdVersion;

    public LgpdConsentService(
            LgpdConsentRepository lgpdConsentRepository,
            @Value("${app.lgpd.current-version:1.0}") String currentLgpdVersion) {
        this.lgpdConsentRepository = lgpdConsentRepository;
        this.currentLgpdVersion = currentLgpdVersion.trim();
    }

    @Transactional
    public String registerConsentForNewUser(User user, HttpServletRequest request) {
        persistConsent(user, request);
        return currentLgpdVersion;
    }

    @Transactional
    public String acceptCurrentTerms(User user, HttpServletRequest request) {
        if (!lgpdConsentRepository.existsByUserIdAndTermVersion(user.getId(), currentLgpdVersion)) {
            persistConsent(user, request);
        }
        return currentLgpdVersion;
    }

    public boolean hasAcceptedCurrentTerms(String userId) {
        return lgpdConsentRepository.existsByUserIdAndTermVersion(userId, currentLgpdVersion);
    }

    public Optional<String> getLatestAcceptedVersion(String userId) {
        return lgpdConsentRepository.findTopByUserIdOrderByCreatedAtDesc(userId)
                .map(LgpdConsent::getTermVersion);
    }

    public String getCurrentLgpdVersion() {
        return currentLgpdVersion;
    }

    public boolean isCurrentVersion(String acceptedVersion) {
        return acceptedVersion != null && currentLgpdVersion.equals(acceptedVersion.trim());
    }

    private void persistConsent(User user, HttpServletRequest request) {
        LgpdConsent consent = LgpdConsent.builder()
                .user(user)
                .termVersion(currentLgpdVersion)
                .ipAddress(extractClientIp(request))
                .userAgent(extractUserAgent(request))
                .build();

        lgpdConsentRepository.save(consent);
        log.info("Recorded LGPD consent version {}", currentLgpdVersion);
    }

    private String extractClientIp(HttpServletRequest request) {
        if (request == null) {
            return null;
        }

        String cfConnectingIp = normalizeOptionalText(request.getHeader(HEADER_CF_CONNECTING_IP));
        if (cfConnectingIp != null) {
            return truncate(cfConnectingIp, MAX_IP_ADDRESS_LENGTH);
        }

        String xForwardedFor = normalizeOptionalText(request.getHeader(HEADER_X_FORWARDED_FOR));
        if (xForwardedFor != null) {
            String firstIp = extractFirstForwardedIp(xForwardedFor);
            if (firstIp != null) {
                return truncate(firstIp, MAX_IP_ADDRESS_LENGTH);
            }
        }

        String remoteAddr = normalizeOptionalText(request.getRemoteAddr());
        return truncate(remoteAddr, MAX_IP_ADDRESS_LENGTH);
    }

    private String extractFirstForwardedIp(String headerValue) {
        for (String part : headerValue.split(",")) {
            String candidate = normalizeOptionalText(part);
            if (candidate != null) {
                return candidate;
            }
        }
        return null;
    }

    private String extractUserAgent(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        return normalizeOptionalText(request.getHeader(HttpHeaders.USER_AGENT));
    }

    private String normalizeOptionalText(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
    }
}
