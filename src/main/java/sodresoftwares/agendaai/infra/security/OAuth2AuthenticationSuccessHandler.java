package sodresoftwares.agendaai.infra.security;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.security.web.authentication.SimpleUrlAuthenticationSuccessHandler;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;
import sodresoftwares.agendaai.service.OAuth2AuthenticationService;
import sodresoftwares.agendaai.service.RefreshTokenService;

import java.io.IOException;

@Component
@Slf4j
public class OAuth2AuthenticationSuccessHandler extends SimpleUrlAuthenticationSuccessHandler {

    private static final String OAUTH2_INVALID_PROFILE_ERROR = "oauth2_invalid_profile";

    private final OAuth2AuthenticationService oAuth2AuthenticationService;
    private final RefreshTokenService refreshTokenService;
    private final String oauth2RedirectUrl;

    public OAuth2AuthenticationSuccessHandler(
            OAuth2AuthenticationService oAuth2AuthenticationService,
            RefreshTokenService refreshTokenService,
            @Value("${app.security.oauth2-redirect}") String oauth2RedirectUrl) {
        this.oAuth2AuthenticationService = oAuth2AuthenticationService;
        this.refreshTokenService = refreshTokenService;
        this.oauth2RedirectUrl = oauth2RedirectUrl;
    }

    @Override
    public void onAuthenticationSuccess(
            HttpServletRequest request,
            HttpServletResponse response,
            Authentication authentication) throws IOException, ServletException {

        OAuth2User oAuth2User = (OAuth2User) authentication.getPrincipal();
        String email = oAuth2User.getAttribute("email");
        String googleId = oAuth2User.getAttribute("sub");
        String name = oAuth2User.getAttribute("name");

        if (email == null || email.isBlank() || googleId == null || googleId.isBlank()) {
            log.warn("OAuth2 authentication failed: missing required email or sub attribute");
            String errorRedirectUrl = UriComponentsBuilder.fromUriString(oauth2RedirectUrl)
                    .queryParam("error", OAUTH2_INVALID_PROFILE_ERROR)
                    .build()
                    .toUriString();
            getRedirectStrategy().sendRedirect(request, response, errorRedirectUrl);
            return;
        }

        String rawRefreshToken = oAuth2AuthenticationService.authenticateWithGoogle(email, googleId, name);
        ResponseCookie refreshCookie = refreshTokenService.buildRefreshTokenCookie(rawRefreshToken);
        response.addHeader(HttpHeaders.SET_COOKIE, refreshCookie.toString());

        getRedirectStrategy().sendRedirect(request, response, oauth2RedirectUrl);
    }
}
