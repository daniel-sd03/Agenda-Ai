package sodresoftwares.login.infra.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.user.OAuth2User;
import sodresoftwares.login.model.user.User;
import sodresoftwares.login.model.user.UserRole;
import sodresoftwares.login.repository.UserRepository;
import sodresoftwares.login.service.RefreshTokenService;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("OAuth2AuthenticationSuccessHandler Tests")
class OAuth2AuthenticationSuccessHandlerTest {

    private static final String EMAIL = "user@example.com";
    private static final String GOOGLE_ID = "1234567890";
    private static final String RAW_REFRESH_TOKEN = "opaque-refresh-token";
    private static final String REDIRECT_URL = "http://localhost:5173/oauth/callback";

    @Mock
    private UserRepository userRepository;

    @Mock
    private RefreshTokenService refreshTokenService;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private HttpServletRequest request;

    @Mock
    private HttpServletResponse response;

    @Mock
    private Authentication authentication;

    @Mock
    private OAuth2User oAuth2User;

    private OAuth2AuthenticationSuccessHandler successHandler;
    private ResponseCookie refreshCookie;

    @BeforeEach
    void setUp() {
        successHandler = new OAuth2AuthenticationSuccessHandler(
                userRepository,
                refreshTokenService,
                passwordEncoder,
                REDIRECT_URL
        );

        refreshCookie = ResponseCookie.from(RefreshTokenService.REFRESH_TOKEN_COOKIE_NAME, RAW_REFRESH_TOKEN)
                .httpOnly(true)
                .path("/api/auth")
                .sameSite("Lax")
                .maxAge(Duration.ofDays(30))
                .build();

        when(authentication.getPrincipal()).thenReturn(oAuth2User);
        when(response.encodeRedirectURL(anyString())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    @DisplayName("Scenario 1: Should log in existing Google user without querying by login, sync email and emit HttpOnly refresh cookie")
    void onAuthenticationSuccess_Scenario1_ExistingGoogleUser() throws Exception {
        when(oAuth2User.getAttribute("email")).thenReturn(EMAIL);
        when(oAuth2User.getAttribute("sub")).thenReturn(GOOGLE_ID);

        User existingUser = User.builder()
                .id("user-1")
                .login("old-email@example.com")
                .googleId(GOOGLE_ID)
                .role(UserRole.USER)
                .build();

        when(userRepository.findByGoogleId(GOOGLE_ID)).thenReturn(existingUser);
        when(userRepository.saveAndFlush(existingUser)).thenReturn(existingUser);
        when(refreshTokenService.createRefreshToken(existingUser)).thenReturn(RAW_REFRESH_TOKEN);
        when(refreshTokenService.buildRefreshTokenCookie(RAW_REFRESH_TOKEN)).thenReturn(refreshCookie);

        successHandler.onAuthenticationSuccess(request, response, authentication);

        assertThat(existingUser.getLogin()).isEqualTo(EMAIL);
        verify(userRepository, never()).findByLogin(any());
        verify(userRepository).saveAndFlush(existingUser);
        verify(refreshTokenService).createRefreshToken(existingUser);
        assertCookieAndRedirect();
    }

    @Test
    @DisplayName("Scenario 2: Should link Google ID to existing standard user by email and emit HttpOnly refresh cookie")
    void onAuthenticationSuccess_Scenario2_LinkExistingUserByEmail() throws Exception {
        when(oAuth2User.getAttribute("email")).thenReturn(EMAIL);
        when(oAuth2User.getAttribute("sub")).thenReturn(GOOGLE_ID);

        User standardUser = User.builder()
                .id("user-2")
                .login(EMAIL)
                .googleId(null)
                .role(UserRole.USER)
                .build();

        when(userRepository.findByGoogleId(GOOGLE_ID)).thenReturn(null);
        when(userRepository.findByLogin(EMAIL)).thenReturn(standardUser);
        when(userRepository.saveAndFlush(standardUser)).thenReturn(standardUser);
        when(refreshTokenService.createRefreshToken(standardUser)).thenReturn(RAW_REFRESH_TOKEN);
        when(refreshTokenService.buildRefreshTokenCookie(RAW_REFRESH_TOKEN)).thenReturn(refreshCookie);

        successHandler.onAuthenticationSuccess(request, response, authentication);

        assertThat(standardUser.getGoogleId()).isEqualTo(GOOGLE_ID);
        verify(userRepository).saveAndFlush(standardUser);
        verify(refreshTokenService).createRefreshToken(standardUser);
        assertCookieAndRedirect();
    }

    @Test
    @DisplayName("Scenario 3: Should persist new user with saveAndFlush before creating refresh token")
    void onAuthenticationSuccess_Scenario3_CreateNewUser() throws Exception {
        when(oAuth2User.getAttribute("email")).thenReturn(EMAIL);
        when(oAuth2User.getAttribute("sub")).thenReturn(GOOGLE_ID);

        when(userRepository.findByGoogleId(GOOGLE_ID)).thenReturn(null);
        when(userRepository.findByLogin(EMAIL)).thenReturn(null);
        when(passwordEncoder.encode(anyString())).thenReturn("$2a$10$encodedRandomPassword");

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        when(userRepository.saveAndFlush(userCaptor.capture())).thenAnswer(invocation -> {
            User u = invocation.getArgument(0);
            u.setId("generated-user-id");
            return u;
        });
        when(refreshTokenService.createRefreshToken(any(User.class))).thenReturn(RAW_REFRESH_TOKEN);
        when(refreshTokenService.buildRefreshTokenCookie(RAW_REFRESH_TOKEN)).thenReturn(refreshCookie);

        successHandler.onAuthenticationSuccess(request, response, authentication);

        User newUser = userCaptor.getValue();
        assertThat(newUser.getLogin()).isEqualTo(EMAIL);
        assertThat(newUser.getGoogleId()).isEqualTo(GOOGLE_ID);
        assertThat(newUser.getRole()).isEqualTo(UserRole.USER);
        assertThat(newUser.getPassword()).isEqualTo("$2a$10$encodedRandomPassword");

        var inOrder = inOrder(userRepository, refreshTokenService);
        inOrder.verify(userRepository).saveAndFlush(newUser);
        inOrder.verify(refreshTokenService).createRefreshToken(newUser);

        assertCookieAndRedirect();
    }

    @Test
    @DisplayName("Should redirect with oauth2_invalid_profile error query param when required attributes are missing")
    void onAuthenticationSuccess_MissingAttributes() throws Exception {
        when(oAuth2User.getAttribute("email")).thenReturn(null);
        when(oAuth2User.getAttribute("sub")).thenReturn(GOOGLE_ID);

        successHandler.onAuthenticationSuccess(request, response, authentication);

        verifyNoInteractions(userRepository, refreshTokenService);
        verify(response, never()).addHeader(eq(HttpHeaders.SET_COOKIE), anyString());
        verify(response).sendRedirect(REDIRECT_URL + "?error=oauth2_invalid_profile");
    }

    private void assertCookieAndRedirect() throws Exception {
        ArgumentCaptor<String> cookieHeaderCaptor = ArgumentCaptor.forClass(String.class);
        verify(response).addHeader(eq(HttpHeaders.SET_COOKIE), cookieHeaderCaptor.capture());

        assertThat(cookieHeaderCaptor.getValue())
                .contains("refresh_token=" + RAW_REFRESH_TOKEN)
                .contains("Path=/api/auth")
                .contains("Max-Age=2592000")
                .contains("HttpOnly")
                .contains("SameSite=Lax");

        verify(response).sendRedirect(REDIRECT_URL);
    }
}
