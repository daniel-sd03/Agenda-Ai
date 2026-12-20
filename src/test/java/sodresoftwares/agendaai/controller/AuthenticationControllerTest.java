package sodresoftwares.agendaai.controller;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.security.autoconfigure.SecurityAutoConfiguration;
import org.springframework.boot.security.oauth2.client.autoconfigure.OAuth2ClientAutoConfiguration;
import org.springframework.boot.security.oauth2.client.autoconfigure.servlet.OAuth2ClientWebSecurityAutoConfiguration;
import org.springframework.boot.test.autoconfigure.json.AutoConfigureJsonTesters;
import org.springframework.boot.test.context.TestConfiguration;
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
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import sodresoftwares.agendaai.dto.AuthenticationDTO;
import sodresoftwares.agendaai.dto.ForgotPasswordDTO;
import sodresoftwares.agendaai.dto.ResetPasswordDTO;
import sodresoftwares.agendaai.dto.VerifyEmailDTO;
import sodresoftwares.agendaai.infra.config.WebMvcConfig;
import sodresoftwares.agendaai.infra.exception.AppException;
import sodresoftwares.agendaai.infra.exception.GlobalExceptionHandler;
import sodresoftwares.agendaai.infra.security.EmailVerificationInterceptor;
import sodresoftwares.agendaai.infra.security.LgpdConsentInterceptor;
import sodresoftwares.agendaai.infra.security.SecurityFilter;
import sodresoftwares.agendaai.model.user.User;
import sodresoftwares.agendaai.model.user.UserRole;
import sodresoftwares.agendaai.service.AccountVerificationService;
import sodresoftwares.agendaai.service.AuthenticationService;
import sodresoftwares.agendaai.service.RefreshTokenService;

import java.time.Duration;
import java.util.List;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(
        controllers = AuthenticationController.class,
        excludeFilters = @ComponentScan.Filter(
                type = FilterType.ASSIGNABLE_TYPE,
                classes = {
                        SecurityFilter.class,
                        WebMvcConfig.class,
                        EmailVerificationInterceptor.class,
                        LgpdConsentInterceptor.class
                }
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
        GlobalExceptionHandler.class,
        AuthenticationControllerTest.AuthenticationPrincipalResolverConfig.class
})
@DisplayName("AuthenticationController Tests")
class AuthenticationControllerTest {

    private static final String USER_ID = "user-123";

    @TestConfiguration
    static class AuthenticationPrincipalResolverConfig implements WebMvcConfigurer {
        @Override
        public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
            resolvers.add(new AuthenticationPrincipalArgumentResolver());
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JacksonTester<Object> jsonTester;

    @MockitoBean
    private AuthenticationService authService;

    @MockitoBean
    private AccountVerificationService accountVerificationService;

    @MockitoBean
    private RefreshTokenService refreshTokenService;

    private AuthenticationDTO authenticationDTO;

    @BeforeEach
    void setUp() {
        authenticationDTO = new AuthenticationDTO("user@test.com", "password123");
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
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

    // ==================== VERIFY EMAIL TESTS ====================

    @Test
    @DisplayName("Should verify email and return 200 OK with updated access token")
    void testVerifyEmail_Success() throws Exception {
        authenticateAsUser(false);
        VerifyEmailDTO dto = new VerifyEmailDTO("123456");
        when(accountVerificationService.verifyEmail(eq(USER_ID), any(VerifyEmailDTO.class)))
                .thenReturn("refreshed-verified-jwt");

        mockMvc.perform(post("/auth/verify-email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonTester.write(dto).getJson()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token", is("refreshed-verified-jwt")));

        verify(accountVerificationService).verifyEmail(eq(USER_ID), any(VerifyEmailDTO.class));
    }

    @Test
    @DisplayName("Should return 400 VALIDATION_ERROR when verification code is not 6 digits")
    void testVerifyEmail_InvalidFormat() throws Exception {
        authenticateAsUser(false);
        VerifyEmailDTO dto = new VerifyEmailDTO("12ab");

        mockMvc.perform(post("/auth/verify-email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonTester.write(dto).getJson()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode", is("VALIDATION_ERROR")));

        verifyNoInteractions(accountVerificationService);
    }

    @Test
    @DisplayName("Should return 401 UNAUTHORIZED when calling verify-email without authentication")
    void testVerifyEmail_Unauthenticated() throws Exception {
        VerifyEmailDTO dto = new VerifyEmailDTO("123456");

        mockMvc.perform(post("/auth/verify-email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonTester.write(dto).getJson()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode", is("UNAUTHORIZED")));

        verifyNoInteractions(accountVerificationService);
    }

    // ==================== RESEND VERIFICATION TESTS ====================

    @Test
    @DisplayName("Should resend verification email and return 204 No Content")
    void testResendVerification_Success() throws Exception {
        authenticateAsUser(false);
        doNothing().when(accountVerificationService).resendVerification(USER_ID);

        mockMvc.perform(post("/auth/resend-verification"))
                .andExpect(status().isNoContent());

        verify(accountVerificationService).resendVerification(USER_ID);
    }

    @Test
    @DisplayName("Should return 429 VERIFICATION_CODE_COOLDOWN when resend is requested during cooldown")
    void testResendVerification_Cooldown() throws Exception {
        authenticateAsUser(false);
        doThrow(new AppException(HttpStatus.TOO_MANY_REQUESTS, "VERIFICATION_CODE_COOLDOWN", "Wait before retrying."))
                .when(accountVerificationService).resendVerification(USER_ID);

        mockMvc.perform(post("/auth/resend-verification"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.status", is(429)))
                .andExpect(jsonPath("$.errorCode", is("VERIFICATION_CODE_COOLDOWN")));
    }

    @Test
    @DisplayName("Should return 400 EMAIL_ALREADY_VERIFIED when resending for verified user")
    void testResendVerification_AlreadyVerified() throws Exception {
        authenticateAsUser(true);
        doThrow(new AppException(HttpStatus.BAD_REQUEST, "EMAIL_ALREADY_VERIFIED", "Email is already verified."))
                .when(accountVerificationService).resendVerification(USER_ID);

        mockMvc.perform(post("/auth/resend-verification"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status", is(400)))
                .andExpect(jsonPath("$.errorCode", is("EMAIL_ALREADY_VERIFIED")));
    }

    @Test
    @DisplayName("Should return 401 UNAUTHORIZED when calling resend-verification without authentication")
    void testResendVerification_Unauthenticated() throws Exception {
        mockMvc.perform(post("/auth/resend-verification"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode", is("UNAUTHORIZED")));

        verifyNoInteractions(accountVerificationService);
    }

    // ==================== FORGOT PASSWORD TESTS ====================

    @Test
    @DisplayName("Should return 204 No Content on forgot-password request")
    void testForgotPassword_Success() throws Exception {
        ForgotPasswordDTO dto = new ForgotPasswordDTO("user@test.com");
        doNothing().when(accountVerificationService).forgotPassword(any(ForgotPasswordDTO.class));

        mockMvc.perform(post("/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonTester.write(dto).getJson()))
                .andExpect(status().isNoContent());

        verify(accountVerificationService).forgotPassword(any(ForgotPasswordDTO.class));
    }

    @Test
    @DisplayName("Should return 400 VALIDATION_ERROR on forgot-password with invalid email")
    void testForgotPassword_InvalidEmail() throws Exception {
        ForgotPasswordDTO dto = new ForgotPasswordDTO("not-an-email");

        mockMvc.perform(post("/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonTester.write(dto).getJson()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode", is("VALIDATION_ERROR")));

        verifyNoInteractions(accountVerificationService);
    }

    // ==================== RESET PASSWORD TESTS ====================

    @Test
    @DisplayName("Should reset password and return 204 No Content")
    void testResetPassword_Success() throws Exception {
        ResetPasswordDTO dto = new ResetPasswordDTO("user@test.com", "654321", "NewStrongPass123", "NewStrongPass123");
        doNothing().when(accountVerificationService).resetPassword(any(ResetPasswordDTO.class));

        mockMvc.perform(post("/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonTester.write(dto).getJson()))
                .andExpect(status().isNoContent());

        verify(accountVerificationService).resetPassword(any(ResetPasswordDTO.class));
    }

    @Test
    @DisplayName("Should return 400 VALIDATION_ERROR on reset-password with invalid payload")
    void testResetPassword_InvalidPayload() throws Exception {
        ResetPasswordDTO dto = new ResetPasswordDTO("bad-email", "123", "short", "");

        mockMvc.perform(post("/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonTester.write(dto).getJson()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode", is("VALIDATION_ERROR")));

        verifyNoInteractions(accountVerificationService);
    }

    @Test
    @DisplayName("Should return 400 PASSWORD_MISMATCH when reset-password confirmation diverges")
    void testResetPassword_PasswordMismatch() throws Exception {
        ResetPasswordDTO dto = new ResetPasswordDTO("user@test.com", "654321", "NewStrongPass123", "OtherPass456");
        doThrow(new AppException(HttpStatus.BAD_REQUEST, "PASSWORD_MISMATCH", "Passwords do not match."))
                .when(accountVerificationService).resetPassword(any(ResetPasswordDTO.class));

        mockMvc.perform(post("/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonTester.write(dto).getJson()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status", is(400)))
                .andExpect(jsonPath("$.errorCode", is("PASSWORD_MISMATCH")));
    }

    @Test
    @DisplayName("Should return 400 INVALID_VERIFICATION_CODE when reset-password fails verification")
    void testResetPassword_InvalidCode() throws Exception {
        ResetPasswordDTO dto = new ResetPasswordDTO("user@test.com", "000000", "NewStrongPass123", "NewStrongPass123");
        doThrow(new AppException(HttpStatus.BAD_REQUEST, "INVALID_VERIFICATION_CODE", "Invalid or expired verification code."))
                .when(accountVerificationService).resetPassword(any(ResetPasswordDTO.class));

        mockMvc.perform(post("/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonTester.write(dto).getJson()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status", is(400)))
                .andExpect(jsonPath("$.errorCode", is("INVALID_VERIFICATION_CODE")));
    }

    private void authenticateAsUser(boolean emailVerified) {
        User principal = User.builder()
                .id(USER_ID)
                .login("user@test.com")
                .role(UserRole.PROFESSIONAL)
                .emailVerified(emailVerified)
                .build();
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities())
        );
    }
}
