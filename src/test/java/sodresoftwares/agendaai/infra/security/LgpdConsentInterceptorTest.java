package sodresoftwares.agendaai.infra.security;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import sodresoftwares.agendaai.infra.exception.AppException;
import sodresoftwares.agendaai.model.user.User;
import sodresoftwares.agendaai.model.user.UserRole;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("LgpdConsentInterceptor Tests")
class LgpdConsentInterceptorTest {

    private static final String CURRENT_VERSION = "2.0";

    private LgpdConsentInterceptor interceptor;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        interceptor = new LgpdConsentInterceptor(CURRENT_VERSION);
        request = new MockHttpServletRequest("GET", "/businesses/me");
        response = new MockHttpServletResponse();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("Should block authenticated PROFESSIONAL with 403 LGPD_CONSENT_REQUIRED when acceptedLgpdVersion is null or blank")
    void shouldBlockWithConsentRequiredWhenNeverAccepted() {
        authenticate(UserRole.PROFESSIONAL, null);

        assertThatThrownBy(() -> interceptor.preHandle(request, response, new Object()))
                .isInstanceOf(AppException.class)
                .hasMessage("You must accept the LGPD terms to access this resource.")
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(appEx.getErrorCode()).isEqualTo("LGPD_CONSENT_REQUIRED");
                });

        authenticate(UserRole.PROFESSIONAL, "   ");

        assertThatThrownBy(() -> interceptor.preHandle(request, response, new Object()))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(appEx.getErrorCode()).isEqualTo("LGPD_CONSENT_REQUIRED");
                });
    }

    @Test
    @DisplayName("Should block authenticated PROFESSIONAL with 403 LGPD_TERMS_UPDATED when accepted version is outdated")
    void shouldBlockWithTermsUpdatedWhenVersionOutdated() {
        authenticate(UserRole.PROFESSIONAL, "1.0");

        assertThatThrownBy(() -> interceptor.preHandle(request, response, new Object()))
                .isInstanceOf(AppException.class)
                .hasMessage("Our LGPD terms have been updated. Please accept the latest version to continue.")
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(appEx.getErrorCode()).isEqualTo("LGPD_TERMS_UPDATED");
                });
    }

    @Test
    @DisplayName("Should allow authenticated PROFESSIONAL when accepted version matches current version")
    void shouldAllowWhenVersionMatchesCurrent() {
        authenticate(UserRole.PROFESSIONAL, CURRENT_VERSION);

        boolean allowed = interceptor.preHandle(request, response, new Object());

        assertThat(allowed).isTrue();
    }

    @Test
    @DisplayName("Should allow ADMIN even when LGPD consent is missing or outdated")
    void shouldAllowAdminRegardlessOfLgpdConsent() {
        authenticate(UserRole.ADMIN, null);
        assertThat(interceptor.preHandle(request, response, new Object())).isTrue();

        authenticate(UserRole.ADMIN, "1.0");
        assertThat(interceptor.preHandle(request, response, new Object())).isTrue();
    }

    @Test
    @DisplayName("Should allow unauthenticated request")
    void shouldAllowUnauthenticatedRequest() {
        assertThat(interceptor.preHandle(request, response, new Object())).isTrue();
    }

    private void authenticate(UserRole role, String acceptedLgpdVersion) {
        User user = User.builder()
                .id("user-123")
                .login("pro@agendaai.com")
                .role(role)
                .emailVerified(true)
                .acceptedLgpdVersion(acceptedLgpdVersion)
                .build();
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities())
        );
    }
}
