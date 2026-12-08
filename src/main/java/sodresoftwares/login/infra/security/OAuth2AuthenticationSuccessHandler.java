package sodresoftwares.login.infra.security;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.security.web.authentication.SimpleUrlAuthenticationSuccessHandler;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;
import sodresoftwares.login.model.user.User;
import sodresoftwares.login.model.user.UserRole;
import sodresoftwares.login.repository.UserRepository;
import sodresoftwares.login.service.RefreshTokenService;

import java.io.IOException;
import java.util.UUID;

@Component
@Slf4j
public class OAuth2AuthenticationSuccessHandler extends SimpleUrlAuthenticationSuccessHandler {

    private static final String OAUTH2_INVALID_PROFILE_ERROR = "oauth2_invalid_profile";

    private final UserRepository userRepository;
    private final RefreshTokenService refreshTokenService;
    private final PasswordEncoder passwordEncoder;
    private final String oauth2RedirectUrl;

    public OAuth2AuthenticationSuccessHandler(
            UserRepository userRepository,
            RefreshTokenService refreshTokenService,
            PasswordEncoder passwordEncoder,
            @Value("${app.security.oauth2-redirect}") String oauth2RedirectUrl) {
        this.userRepository = userRepository;
        this.refreshTokenService = refreshTokenService;
        this.passwordEncoder = passwordEncoder;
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

        if (email == null || email.isBlank() || googleId == null || googleId.isBlank()) {
            log.warn("OAuth2 authentication failed: missing required email or sub attribute");
            String errorRedirectUrl = UriComponentsBuilder.fromUriString(oauth2RedirectUrl)
                    .queryParam("error", OAUTH2_INVALID_PROFILE_ERROR)
                    .build()
                    .toUriString();
            getRedirectStrategy().sendRedirect(request, response, errorRedirectUrl);
            return;
        }

        User userByGoogleId = userRepository.findByGoogleId(googleId);
        User finalUser;

        // Scenario 1: Existing Google Auth user
        if (userByGoogleId != null) {
            finalUser = userByGoogleId;

            if (!finalUser.getLogin().equals(email)) {
                finalUser.setLogin(email);
                finalUser = userRepository.saveAndFlush(finalUser);
                log.info("Synced OAuth2 user email for userId={}", finalUser.getId());
            }
        } else {
            User userByEmail = (User) userRepository.findByLogin(email);

            // Scenario 2: Existing standard user logging in with Google for the first time
            if (userByEmail != null) {
                finalUser = userByEmail;
                finalUser.setGoogleId(googleId);
                finalUser = userRepository.saveAndFlush(finalUser);
                log.info("Linked Google account to existing userId={}", finalUser.getId());
            }
            // Scenario 3: Brand new user
            else {
                User newUser = User.builder()
                        .login(email)
                        .googleId(googleId)
                        .password(passwordEncoder.encode(UUID.randomUUID().toString()))
                        .role(UserRole.USER)
                        .build();
                finalUser = userRepository.saveAndFlush(newUser);
                log.info("Provisioned new OAuth2 user with userId={}", finalUser.getId());
            }
        }

        String rawRefreshToken = refreshTokenService.createRefreshToken(finalUser);
        ResponseCookie refreshCookie = refreshTokenService.buildRefreshTokenCookie(rawRefreshToken);
        response.addHeader(HttpHeaders.SET_COOKIE, refreshCookie.toString());

        getRedirectStrategy().sendRedirect(request, response, oauth2RedirectUrl);
    }
}
