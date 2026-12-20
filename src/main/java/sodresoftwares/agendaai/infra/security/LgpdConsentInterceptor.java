package sodresoftwares.agendaai.infra.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import sodresoftwares.agendaai.infra.exception.AppException;
import sodresoftwares.agendaai.model.user.User;
import sodresoftwares.agendaai.model.user.UserRole;

@Component
@Slf4j
public class LgpdConsentInterceptor implements HandlerInterceptor {

    private final String currentLgpdVersion;

    public LgpdConsentInterceptor(@Value("${app.lgpd.current-version:1.0}") String currentLgpdVersion) {
        this.currentLgpdVersion = currentLgpdVersion.trim();
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof User user)) {
            return true;
        }

        if (user.getRole() == UserRole.ADMIN) {
            return true;
        }

        String acceptedVersion = user.getAcceptedLgpdVersion();
        if (acceptedVersion == null || acceptedVersion.isBlank()) {
            log.warn("Blocked access: LGPD consent is required");
            throw new AppException(
                    HttpStatus.FORBIDDEN,
                    "LGPD_CONSENT_REQUIRED",
                    "You must accept the LGPD terms to access this resource."
            );
        }

        if (!currentLgpdVersion.equals(acceptedVersion.trim())) {
            log.warn("Blocked access: LGPD terms version is outdated");
            throw new AppException(
                    HttpStatus.FORBIDDEN,
                    "LGPD_TERMS_UPDATED",
                    "Our LGPD terms have been updated. Please accept the latest version to continue."
            );
        }

        return true;
    }
}
