package sodresoftwares.agendaai;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.security.access.hierarchicalroles.RoleHierarchy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import sodresoftwares.agendaai.infra.logging.RequestLoggingFilter;
import sodresoftwares.agendaai.infra.security.SecurityFilter;

import java.util.Collection;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@DisplayName("AgendaAiApplication Integration Tests")
class AgendaAiApplicationTests {

    @Autowired
    private FilterRegistrationBean<SecurityFilter> securityFilterRegistration;

    @Autowired
    private FilterRegistrationBean<RequestLoggingFilter> requestLoggingFilterRegistration;

    @Autowired
    private RoleHierarchy roleHierarchy;

    @Test
    @DisplayName("Should load context with duplicate filter registrations disabled and role hierarchy configured")
    void contextLoads() {
        assertThat(securityFilterRegistration.isEnabled()).isFalse();
        assertThat(requestLoggingFilterRegistration.isEnabled()).isFalse();

        Collection<? extends GrantedAuthority> reachable = roleHierarchy.getReachableGrantedAuthorities(
                List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))
        );
        assertThat(reachable)
                .extracting(GrantedAuthority::getAuthority)
                .containsExactlyInAnyOrder("ROLE_ADMIN", "ROLE_PROFESSIONAL");
    }
}
