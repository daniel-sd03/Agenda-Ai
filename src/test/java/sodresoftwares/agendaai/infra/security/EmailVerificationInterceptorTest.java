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

@DisplayName("EmailVerificationInterceptor Tests")
class EmailVerificationInterceptorTest {

    private EmailVerificationInterceptor interceptor;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        interceptor = new EmailVerificationInterceptor();
        request = new MockHttpServletRequest("GET", "/businesses/me");
        response = new MockHttpServletResponse();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("Should block unverified PROFESSIONAL with 403 EMAIL_NOT_VERIFIED")
    void shouldBlockUnverifiedProfessional() {
        authenticate(UserRole.PROFESSIONAL, false);

        assertThatThrownBy(() -> interceptor.preHandle(request, response, new Object()))
                .isInstanceOf(AppException.class)
                .hasMessage("Please verify your email to access this resource.")
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(appEx.getErrorCode()).isEqualTo("EMAIL_NOT_VERIFIED");
                });
    }

    @Test
    @DisplayName("Should allow verified PROFESSIONAL")
    void shouldAllowVerifiedProfessional() {
        authenticate(UserRole.PROFESSIONAL, true);

        boolean allowed = interceptor.preHandle(request, response, new Object());

        assertThat(allowed).isTrue();
    }

    @Test
    @DisplayName("Should allow ADMIN even when emailVerified is false")
    void shouldAllowAdminRegardlessOfEmailVerification() {
        authenticate(UserRole.ADMIN, false);

        boolean allowed = interceptor.preHandle(request, response, new Object());

        assertThat(allowed).isTrue();
    }

    @Test
    @DisplayName("Should allow request when no authentication is present in SecurityContext")
    void shouldAllowUnauthenticatedRequest() {
        boolean allowed = interceptor.preHandle(request, response, new Object());

        assertThat(allowed).isTrue();
    }

    private void authenticate(UserRole role, boolean emailVerified) {
        User user = User.builder()
                .id("user-123")
                .login("pro@agendaai.com")
                .role(role)
                .emailVerified(emailVerified)
                .build();
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities())
        );
    }
}
