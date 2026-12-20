package sodresoftwares.agendaai.infra.config;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import sodresoftwares.agendaai.infra.security.EmailVerificationInterceptor;
import sodresoftwares.agendaai.infra.security.LgpdConsentInterceptor;

@Configuration
@RequiredArgsConstructor
public class WebMvcConfig implements WebMvcConfigurer {

    private static final String[] EXCLUDED_PATHS = {
            "/auth/**",
            "/users/professional",
            "/users/me",
            "/users/me/password",
            "/users/me/lgpd-consent",
            "/oauth2/**",
            "/login/oauth2/**",
            "/v3/api-docs/**",
            "/swagger-ui/**",
            "/swagger-ui.html",
            "/actuator/**",
            "/error"
    };

    private final EmailVerificationInterceptor emailVerificationInterceptor;
    private final LgpdConsentInterceptor lgpdConsentInterceptor;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(emailVerificationInterceptor)
                .addPathPatterns("/**")
                .excludePathPatterns(EXCLUDED_PATHS);

        registry.addInterceptor(lgpdConsentInterceptor)
                .addPathPatterns("/**")
                .excludePathPatterns(EXCLUDED_PATHS);
    }
}
