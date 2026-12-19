package sodresoftwares.agendaai.infra.logging;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import sodresoftwares.agendaai.model.user.User;
import sodresoftwares.agendaai.model.user.UserRole;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(MockitoExtension.class)
@DisplayName("RequestLoggingFilter Tests")
class RequestLoggingFilterTest {

    private RequestLoggingFilter filter;

    @BeforeEach
    void setUp() {
        filter = new RequestLoggingFilter();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        MDC.clear();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/favicon.ico",
            "/api/actuator/health",
            "/api/actuator/health/liveness",
            "/api/actuator/prometheus"
    })
    @DisplayName("Should bypass logging and MDC population for excluded paths")
    void shouldIgnoreExcludedPaths(String uri) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", uri);
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> mdcUserId = new AtomicReference<>();

        FilterChain chain = (req, res) -> mdcUserId.set(MDC.get("userId"));

        filter.doFilterInternal(request, response, chain);

        assertThat(mdcUserId.get()).isNull();
        assertThat(MDC.getCopyOfContextMap()).isNullOrEmpty();
    }

    @Test
    @DisplayName("Should populate MDC with authenticated user ID and clear after request")
    void shouldPopulateAndClearMdcForRegularRequests() throws Exception {
        User user = User.builder()
                .id("user-123")
                .login("test@example.com")
                .role(UserRole.PROFESSIONAL)
                .build();
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities())
        );

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/auth/login");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> capturedUserId = new AtomicReference<>();
        AtomicReference<String> capturedRequest = new AtomicReference<>();

        FilterChain chain = (req, res) -> {
            capturedUserId.set(MDC.get("userId"));
            capturedRequest.set(MDC.get("request"));
        };

        filter.doFilterInternal(request, response, chain);

        assertThat(capturedUserId.get()).isEqualTo("user-123");
        assertThat(capturedRequest.get()).isEqualTo("POST /api/auth/login");
        assertThat(MDC.getCopyOfContextMap()).isNullOrEmpty();
    }
}
