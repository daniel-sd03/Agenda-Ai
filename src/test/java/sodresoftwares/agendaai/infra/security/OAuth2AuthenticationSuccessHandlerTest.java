package sodresoftwares.agendaai.infra.security;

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
import org.springframework.security.oauth2.core.user.OAuth2User;
import sodresoftwares.agendaai.service.OAuth2AuthenticationService;
import sodresoftwares.agendaai.service.RefreshTokenService;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("OAuth2AuthenticationSuccessHandler Tests")
class OAuth2AuthenticationSuccessHandlerTest {

    private static final String EMAIL = "user@example.com";
    private static final String GOOGLE_ID = "1234567890";
    private static final String FULL_NAME = "Jane Doe";
    private static final String RAW_REFRESH_TOKEN = "opaque-refresh-token";
    private static final String REDIRECT_URL = "http://localhost:5173/oauth/callback";

    @Mock
    private OAuth2AuthenticationService oAuth2AuthenticationService;

    @Mock
    private RefreshTokenService refreshTokenService;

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
                oAuth2AuthenticationService,
                refreshTokenService,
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
    @DisplayName("Should delegate OAuth2 provisioning with email, sub and name to service, set HttpOnly refresh cookie and redirect")
    void onAuthenticationSuccess_Success() throws Exception {
        when(oAuth2User.getAttribute("email")).thenReturn(EMAIL);
        when(oAuth2User.getAttribute("sub")).thenReturn(GOOGLE_ID);
        when(oAuth2User.getAttribute("name")).thenReturn(FULL_NAME);
        when(oAuth2AuthenticationService.authenticateWithGoogle(EMAIL, GOOGLE_ID, FULL_NAME))
                .thenReturn(RAW_REFRESH_TOKEN);
        when(refreshTokenService.buildRefreshTokenCookie(RAW_REFRESH_TOKEN)).thenReturn(refreshCookie);

        successHandler.onAuthenticationSuccess(request, response, authentication);

        verify(oAuth2AuthenticationService).authenticateWithGoogle(EMAIL, GOOGLE_ID, FULL_NAME);
        verify(refreshTokenService).buildRefreshTokenCookie(RAW_REFRESH_TOKEN);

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

    @Test
    @DisplayName("Should redirect with oauth2_invalid_profile error query param when email is missing")
    void onAuthenticationSuccess_MissingEmail() throws Exception {
        when(oAuth2User.getAttribute("email")).thenReturn(null);
        when(oAuth2User.getAttribute("sub")).thenReturn(GOOGLE_ID);

        successHandler.onAuthenticationSuccess(request, response, authentication);

        verifyNoInteractions(oAuth2AuthenticationService, refreshTokenService);
        verify(response, never()).addHeader(eq(HttpHeaders.SET_COOKIE), anyString());
        verify(response).sendRedirect(REDIRECT_URL + "?error=oauth2_invalid_profile");
    }

    @Test
    @DisplayName("Should redirect with oauth2_invalid_profile error query param when sub is blank")
    void onAuthenticationSuccess_BlankGoogleId() throws Exception {
        when(oAuth2User.getAttribute("email")).thenReturn(EMAIL);
        when(oAuth2User.getAttribute("sub")).thenReturn("   ");

        successHandler.onAuthenticationSuccess(request, response, authentication);

        verifyNoInteractions(oAuth2AuthenticationService, refreshTokenService);
        verify(response, never()).addHeader(eq(HttpHeaders.SET_COOKIE), anyString());
        verify(response).sendRedirect(REDIRECT_URL + "?error=oauth2_invalid_profile");
    }
}
