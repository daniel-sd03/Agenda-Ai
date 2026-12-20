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
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import sodresoftwares.agendaai.infra.config.WebMvcConfig;
import sodresoftwares.agendaai.infra.exception.GlobalExceptionHandler;
import sodresoftwares.agendaai.model.user.User;
import sodresoftwares.agendaai.model.user.UserRole;

import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(
        controllers = LgpdConsentWebMvcTest.DummyLgpdController.class,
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
@TestPropertySource(properties = "app.lgpd.current-version=2.0")
@AutoConfigureMockMvc(addFilters = false)
@AutoConfigureJsonTesters
@Import({
        LgpdConsentWebMvcTest.DummyLgpdController.class,
        GlobalExceptionHandler.class,
        EmailVerificationInterceptor.class,
        LgpdConsentInterceptor.class,
        WebMvcConfig.class
})
@DisplayName("LgpdConsentInterceptor WebMvc Tests")
class LgpdConsentWebMvcTest {

    @Autowired
    private MockMvc mockMvc;

    @RestController
    static class DummyLgpdController {
        @GetMapping("/protected-resource")
        public String protectedResource() {
            return "ok";
        }

        @PostMapping("/users/me/lgpd-consent")
        public String lgpdConsentRoute() {
            return "ok";
        }
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("Should return 403 LGPD_CONSENT_REQUIRED on protected endpoint when user never accepted LGPD")
    void shouldReturn403ConsentRequired() throws Exception {
        authenticate(UserRole.PROFESSIONAL, true, null);

        mockMvc.perform(get("/protected-resource"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status", is(403)))
                .andExpect(jsonPath("$.error", is("Forbidden")))
                .andExpect(jsonPath("$.errorCode", is("LGPD_CONSENT_REQUIRED")))
                .andExpect(jsonPath("$.message", is("You must accept the LGPD terms to access this resource.")));
    }

    @Test
    @DisplayName("Should return 403 LGPD_TERMS_UPDATED on protected endpoint when user accepted older LGPD version")
    void shouldReturn403TermsUpdated() throws Exception {
        authenticate(UserRole.PROFESSIONAL, true, "1.0");

        mockMvc.perform(get("/protected-resource"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status", is(403)))
                .andExpect(jsonPath("$.error", is("Forbidden")))
                .andExpect(jsonPath("$.errorCode", is("LGPD_TERMS_UPDATED")))
                .andExpect(jsonPath("$.message", is("Our LGPD terms have been updated. Please accept the latest version to continue.")));
    }

    @Test
    @DisplayName("Should allow protected endpoint when user accepted current LGPD version")
    void shouldAllowProtectedEndpointWhenCurrentVersionAccepted() throws Exception {
        authenticate(UserRole.PROFESSIONAL, true, "2.0");

        mockMvc.perform(get("/protected-resource"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Should allow ADMIN on protected endpoint even without LGPD consent")
    void shouldAllowAdminWithoutLgpdConsent() throws Exception {
        authenticate(UserRole.ADMIN, false, null);

        mockMvc.perform(get("/protected-resource"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Should exclude /users/me/lgpd-consent from both EmailVerificationInterceptor and LgpdConsentInterceptor")
    void shouldExcludeLgpdConsentRouteFromBothInterceptors() throws Exception {
        authenticate(UserRole.PROFESSIONAL, false, null);

        mockMvc.perform(post("/users/me/lgpd-consent"))
                .andExpect(status().isOk());
    }

    private void authenticate(UserRole role, boolean emailVerified, String acceptedLgpdVersion) {
        User user = User.builder()
                .id("user-123")
                .login("pro@agendaai.com")
                .role(role)
                .emailVerified(emailVerified)
                .acceptedLgpdVersion(acceptedLgpdVersion)
                .build();
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities())
        );
    }
}
