package sodresoftwares.agendaai.controller;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.security.autoconfigure.SecurityAutoConfiguration;
import org.springframework.boot.security.oauth2.client.autoconfigure.OAuth2ClientAutoConfiguration;
import org.springframework.boot.security.oauth2.client.autoconfigure.servlet.OAuth2ClientWebSecurityAutoConfiguration;
import org.springframework.boot.test.autoconfigure.json.AutoConfigureJsonTesters;
import org.springframework.boot.test.json.JacksonTester;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseCookie;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import sodresoftwares.agendaai.dto.AuthenticationDTO;
import sodresoftwares.agendaai.dto.RegisterDTO;
import sodresoftwares.agendaai.infra.exception.AppException;
import sodresoftwares.agendaai.infra.exception.GlobalExceptionHandler;
import sodresoftwares.agendaai.infra.security.SecurityFilter;
import sodresoftwares.agendaai.service.AuthenticationService;
import sodresoftwares.agendaai.service.RefreshTokenService;

import java.time.Duration;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(
        controllers = AuthenticationController.class,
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
@Import(GlobalExceptionHandler.class)
@DisplayName("AuthenticationController Tests")
class AuthenticationControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JacksonTester<Object> jsonTester;

    @MockitoBean
    private AuthenticationService authService;

    @MockitoBean
    private RefreshTokenService refreshTokenService;

    private AuthenticationDTO authenticationDTO;
    private RegisterDTO registerDTO;

    @BeforeEach
    void setUp() {
        authenticationDTO = new AuthenticationDTO("user@test.com", "password123");
        registerDTO = new RegisterDTO("user@test.com", "password123");
    }

    // ==================== LOGIN TESTS ====================

    @Test
    @DisplayName("Should login successfully, return access token and emit HttpOnly refresh cookie")
    void testLogin_Success() throws Exception {
        String accessToken = "jwt-token-example";
        String refreshToken = "opaque-refresh-token";
        ResponseCookie refreshCookie = ResponseCookie.from(RefreshTokenService.REFRESH_TOKEN_COOKIE_NAME, refreshToken)
                .httpOnly(true)
                .path("/api/auth")
                .sameSite("Lax")
                .maxAge(Duration.ofDays(30))
                .build();

        when(authService.login(any(AuthenticationDTO.class)))
                .thenReturn(new AuthenticationService.AuthTokens(accessToken, refreshToken));
        when(refreshTokenService.buildRefreshTokenCookie(refreshToken)).thenReturn(refreshCookie);

        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonTester.write(authenticationDTO).getJson()))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, allOf(
                        containsString("refresh_token=opaque-refresh-token"),
                        containsString("HttpOnly"),
                        containsString("Path=/api/auth")
                )))
                .andExpect(jsonPath("$.token", is(accessToken)));

        verify(authService).login(any(AuthenticationDTO.class));
        verify(refreshTokenService).buildRefreshTokenCookie(refreshToken);
    }

    @Test
    @DisplayName("Should return 400 when login or password are blank")
    void testLogin_ValidationErrors() throws Exception {
        AuthenticationDTO invalidDTO = new AuthenticationDTO("", "");

        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonTester.write(invalidDTO).getJson()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode", is("VALIDATION_ERROR")));

        verifyNoInteractions(authService);
    }

    @Test
    @DisplayName("Should return 400 when login is not a valid email")
    void testLogin_InvalidEmail() throws Exception {
        AuthenticationDTO invalidEmailDTO = new AuthenticationDTO("not-an-email", "password123");

        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonTester.write(invalidEmailDTO).getJson()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode", is("VALIDATION_ERROR")))
                .andExpect(jsonPath("$.message", containsString("login")));

        verifyNoInteractions(authService);
    }

    @Test
    @DisplayName("Should return 400 when login password exceeds 72 characters")
    void testLogin_PasswordTooLong() throws Exception {
        AuthenticationDTO longPasswordDTO = new AuthenticationDTO("user@test.com", "a".repeat(73));

        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonTester.write(longPasswordDTO).getJson()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode", is("VALIDATION_ERROR")))
                .andExpect(jsonPath("$.message", containsString("password")));

        verifyNoInteractions(authService);
    }

    // ==================== REGISTER TESTS ====================

    @Test
    @DisplayName("Should register new user successfully (HTTP 201)")
    void testRegister_Success() throws Exception {
        doNothing().when(authService).register(any(RegisterDTO.class));

        mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonTester.write(registerDTO).getJson()))
                .andExpect(status().isCreated());

        verify(authService).register(any(RegisterDTO.class));
    }

    @Test
    @DisplayName("Should return 400 when register fields are blank")
    void testRegister_ValidationErrors() throws Exception {
        RegisterDTO invalidDTO = new RegisterDTO("", "");

        mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonTester.write(invalidDTO).getJson()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode", is("VALIDATION_ERROR")));

        verifyNoInteractions(authService);
    }

    @Test
    @DisplayName("Should return 400 when register login is not a valid email")
    void testRegister_InvalidEmail() throws Exception {
        RegisterDTO invalidEmailDTO = new RegisterDTO("invalid-email", "password123");

        mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonTester.write(invalidEmailDTO).getJson()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode", is("VALIDATION_ERROR")))
                .andExpect(jsonPath("$.message", containsString("login")));

        verifyNoInteractions(authService);
    }

    @Test
    @DisplayName("Should return 400 when register password is shorter than 8 characters")
    void testRegister_PasswordTooShort() throws Exception {
        RegisterDTO shortPasswordDTO = new RegisterDTO("user@test.com", "short77");

        mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonTester.write(shortPasswordDTO).getJson()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode", is("VALIDATION_ERROR")))
                .andExpect(jsonPath("$.message", containsString("password")));

        verifyNoInteractions(authService);
    }

    @Test
    @DisplayName("Should return 400 when register password exceeds 72 characters")
    void testRegister_PasswordTooLong() throws Exception {
        RegisterDTO longPasswordDTO = new RegisterDTO("user@test.com", "a".repeat(73));

        mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonTester.write(longPasswordDTO).getJson()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode", is("VALIDATION_ERROR")))
                .andExpect(jsonPath("$.message", containsString("password")));

        verifyNoInteractions(authService);
    }

    @Test
    @DisplayName("Should return 400 when register login exceeds 255 characters")
    void testRegister_LoginTooLong() throws Exception {
        String longEmail = "a".repeat(247) + "@test.com";
        RegisterDTO longEmailDTO = new RegisterDTO(longEmail, "password123");

        mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonTester.write(longEmailDTO).getJson()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode", is("VALIDATION_ERROR")))
                .andExpect(jsonPath("$.message", containsString("login")));

        verifyNoInteractions(authService);
    }

    // ==================== REFRESH TESTS ====================

    @Test
    @DisplayName("Should rotate refresh token from HttpOnly cookie and return new access token")
    void testRefresh_Success() throws Exception {
        ResponseCookie rotatedCookie = ResponseCookie.from(RefreshTokenService.REFRESH_TOKEN_COOKIE_NAME, "new-refresh-token")
                .httpOnly(true)
                .path("/api/auth")
                .sameSite("Lax")
                .maxAge(Duration.ofDays(30))
                .build();

        when(authService.refresh("old-refresh-token"))
                .thenReturn(new AuthenticationService.AuthTokens("new-access-token", "new-refresh-token"));
        when(refreshTokenService.buildRefreshTokenCookie("new-refresh-token")).thenReturn(rotatedCookie);

        mockMvc.perform(post("/auth/refresh")
                        .cookie(new Cookie(RefreshTokenService.REFRESH_TOKEN_COOKIE_NAME, "old-refresh-token")))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, allOf(
                        containsString("refresh_token=new-refresh-token"),
                        containsString("HttpOnly"),
                        containsString("Path=/api/auth")
                )))
                .andExpect(jsonPath("$.token", is("new-access-token")));

        verify(authService).refresh("old-refresh-token");
        verify(refreshTokenService).buildRefreshTokenCookie("new-refresh-token");
    }

    @Test
    @DisplayName("Should clear refresh cookie and return 401 ErrorResponseDTO when refresh fails with AppException")
    void testRefresh_FailureClearsCookie() throws Exception {
        ResponseCookie clearCookie = ResponseCookie.from(RefreshTokenService.REFRESH_TOKEN_COOKIE_NAME, "")
                .httpOnly(true)
                .path("/api/auth")
                .sameSite("Lax")
                .maxAge(Duration.ZERO)
                .build();

        when(authService.refresh("expired-or-reused"))
                .thenThrow(new AppException(HttpStatus.UNAUTHORIZED, "REFRESH_TOKEN_REUSED", "Refresh token has already been used."));
        when(refreshTokenService.buildClearRefreshTokenCookie()).thenReturn(clearCookie);

        mockMvc.perform(post("/auth/refresh")
                        .cookie(new Cookie(RefreshTokenService.REFRESH_TOKEN_COOKIE_NAME, "expired-or-reused")))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, allOf(
                        containsString("refresh_token="),
                        containsString("Max-Age=0"),
                        containsString("HttpOnly"),
                        containsString("Path=/api/auth")
                )))
                .andExpect(jsonPath("$.status", is(401)))
                .andExpect(jsonPath("$.errorCode", is("REFRESH_TOKEN_REUSED")));

        verify(refreshTokenService).buildClearRefreshTokenCookie();
    }

    // ==================== LOGOUT TESTS ====================

    @Test
    @DisplayName("Should revoke refresh token, clear cookie and return 204 No Content on logout")
    void testLogout_Success() throws Exception {
        ResponseCookie clearCookie = ResponseCookie.from(RefreshTokenService.REFRESH_TOKEN_COOKIE_NAME, "")
                .httpOnly(true)
                .path("/api/auth")
                .sameSite("Lax")
                .maxAge(Duration.ZERO)
                .build();

        doNothing().when(authService).logout("active-refresh-token");
        when(refreshTokenService.buildClearRefreshTokenCookie()).thenReturn(clearCookie);

        mockMvc.perform(post("/auth/logout")
                        .cookie(new Cookie(RefreshTokenService.REFRESH_TOKEN_COOKIE_NAME, "active-refresh-token")))
                .andExpect(status().isNoContent())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, allOf(
                        containsString("refresh_token="),
                        containsString("Max-Age=0"),
                        containsString("HttpOnly"),
                        containsString("Path=/api/auth")
                )));

        verify(authService).logout("active-refresh-token");
        verify(refreshTokenService).buildClearRefreshTokenCookie();
    }
}
