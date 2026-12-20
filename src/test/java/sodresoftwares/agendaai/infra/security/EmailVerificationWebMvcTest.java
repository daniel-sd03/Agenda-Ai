package sodresoftwares.agendaai.infra.security;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.security.autoconfigure.SecurityAutoConfiguration;
import org.springframework.boot.security.oauth2.client.autoconfigure.OAuth2ClientAutoConfiguration;
import org.springframework.boot.security.oauth2.client.autoconfigure.servlet.OAuth2ClientWebSecurityAutoConfiguration;
import org.springframework.boot.test.autoconfigure.json.AutoConfigureJsonTesters;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import sodresoftwares.agendaai.infra.config.WebMvcConfig;
import sodresoftwares.agendaai.infra.exception.GlobalExceptionHandler;
import sodresoftwares.agendaai.model.user.User;
import sodresoftwares.agendaai.model.user.UserRole;

import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(
        controllers = EmailVerificationWebMvcTest.DummyProtectedController.class,
        excludeFilters = @ComponentScan.Filter(
                type = FilterType.ASSIGNABLE_TYPE,
                classes = SecurityFilter.class
        ),
        excludeAutoConfiguration = {
                SecurityAutoConfiguration.class,
                OAuth2ClientAutoConfiguration.class,
                OAuth2ClientWebSecurityAutoConfiguration.class
        }
)
@ActiveProfiles("test")
@AutoConfigureMockMvc(addFilters = false)
@AutoConfigureJsonTesters
@Import({
        EmailVerificationWebMvcTest.DummyProtectedController.class,
        GlobalExceptionHandler.class,
        EmailVerificationInterceptor.class,
        LgpdConsentInterceptor.class,
        WebMvcConfig.class
})
@DisplayName("EmailVerificationInterceptor WebMvc Tests")
class EmailVerificationWebMvcTest {

    @Autowired
    private MockMvc mockMvc;

    @RestController
    static class DummyProtectedController {
        @GetMapping("/protected-resource")
        public String protectedResource() {
            return "ok";
        }

        @GetMapping("/users/me")
        public String excludedMeResource() {
            return "ok";
        }
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("Should return 403 EMAIL_NOT_VERIFIED for unverified PROFESSIONAL accessing protected endpoint")
    void shouldReturn403ForUnverifiedProfessionalOnProtectedEndpoint() throws Exception {
        authenticate(UserRole.PROFESSIONAL, false);

        mockMvc.perform(get("/protected-resource"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status", is(403)))
                .andExpect(jsonPath("$.error", is("Forbidden")))
                .andExpect(jsonPath("$.errorCode", is("EMAIL_NOT_VERIFIED")))
                .andExpect(jsonPath("$.message", is("Please verify your email to access this resource.")));
    }

    @Test
    @DisplayName("Should allow unverified PROFESSIONAL to access excluded /users/me route")
    void shouldAllowUnverifiedProfessionalOnExcludedRoute() throws Exception {
        authenticate(UserRole.PROFESSIONAL, false);

        mockMvc.perform(get("/users/me"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Should allow verified PROFESSIONAL to access protected endpoint")
    void shouldAllowVerifiedProfessionalOnProtectedEndpoint() throws Exception {
        authenticate(UserRole.PROFESSIONAL, true);

        mockMvc.perform(get("/protected-resource"))
                .andExpect(status().isOk());
    }

    private void authenticate(UserRole role, boolean emailVerified) {
        User user = User.builder()
                .id("user-123")
                .login("pro@agendaai.com")
                .role(role)
                .emailVerified(emailVerified)
                .acceptedLgpdVersion("1.0")
                .build();
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities())
        );
    }
}
