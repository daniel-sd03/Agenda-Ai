package sodresoftwares.agendaai.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import sodresoftwares.agendaai.dto.AuthenticationDTO;
import sodresoftwares.agendaai.dto.RegisterDTO;
import sodresoftwares.agendaai.infra.exception.AppException;
import sodresoftwares.agendaai.infra.security.TokenService;
import sodresoftwares.agendaai.model.user.User;
import sodresoftwares.agendaai.model.user.UserRole;
import sodresoftwares.agendaai.repository.UserRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("AuthenticationService Tests")
class AuthenticationServiceTest {

    @Mock
    private AuthenticationManager authenticationManager;

    @Mock
    private TokenService tokenService;

    @Mock
    private RefreshTokenService refreshTokenService;

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @InjectMocks
    private AuthenticationService authService;

    private User testUser;
    private AuthenticationDTO authDTO;
    private RegisterDTO registerDTO;

    private static final String TEST_LOGIN = "user@test.com";
    private static final String RAW_PASSWORD = "password123";
    private static final String ENCODED_PASSWORD = "$2a$10$encodedPasswordHash...";

    @BeforeEach
    void setUp() {
        testUser = User.builder()
                .id("user-123")
                .login(TEST_LOGIN)
                .password(ENCODED_PASSWORD)
                .role(UserRole.USER)
                .build();

        authDTO = new AuthenticationDTO(TEST_LOGIN, RAW_PASSWORD);
        registerDTO = new RegisterDTO(TEST_LOGIN, RAW_PASSWORD);
    }

    // ==================== LOGIN TESTS ====================

    @Test
    @DisplayName("Should login user successfully and return access and refresh tokens")
    void testLogin_Successful() {
        UsernamePasswordAuthenticationToken authenticatedToken = new UsernamePasswordAuthenticationToken(
                testUser, null, testUser.getAuthorities()
        );

        when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class)))
                .thenReturn(authenticatedToken);
        when(tokenService.generateToken(testUser)).thenReturn("valid-jwt-token");
        when(refreshTokenService.createRefreshToken(testUser)).thenReturn("opaque-refresh-token");

        AuthenticationService.AuthTokens result = authService.login(authDTO);

        assertThat(result).isNotNull();
        assertThat(result.accessToken()).isEqualTo("valid-jwt-token");
        assertThat(result.refreshToken()).isEqualTo("opaque-refresh-token");

        verify(authenticationManager).authenticate(any(UsernamePasswordAuthenticationToken.class));
        verify(tokenService).generateToken(testUser);
        verify(refreshTokenService).createRefreshToken(testUser);
    }

    @Test
    @DisplayName("Should normalize login before authenticating")
    void testLogin_NormalizesLogin() {
        AuthenticationDTO mixedCaseDTO = new AuthenticationDTO("  User@Test.COM  ", RAW_PASSWORD);
        UsernamePasswordAuthenticationToken authenticatedToken = new UsernamePasswordAuthenticationToken(
                testUser, null, testUser.getAuthorities()
        );

        when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class)))
                .thenReturn(authenticatedToken);
        when(tokenService.generateToken(testUser)).thenReturn("valid-jwt-token");
        when(refreshTokenService.createRefreshToken(testUser)).thenReturn("opaque-refresh-token");

        authService.login(mixedCaseDTO);

        ArgumentCaptor<UsernamePasswordAuthenticationToken> captor =
                ArgumentCaptor.forClass(UsernamePasswordAuthenticationToken.class);
        verify(authenticationManager).authenticate(captor.capture());
        assertThat(captor.getValue().getPrincipal()).isEqualTo(TEST_LOGIN);
        assertThat(captor.getValue().getCredentials()).isEqualTo(RAW_PASSWORD);
    }

    @Test
    @DisplayName("Should throw exception when login credentials are invalid")
    void testLogin_InvalidCredentials() {
        when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class)))
                .thenThrow(new BadCredentialsException("Invalid credentials"));

        assertThatThrownBy(() -> authService.login(authDTO))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessage("Invalid credentials");

        verify(authenticationManager).authenticate(any(UsernamePasswordAuthenticationToken.class));
        verify(tokenService, never()).generateToken(any());
        verify(refreshTokenService, never()).createRefreshToken(any());
    }

    // ==================== REGISTER TESTS ====================

    @Test
    @DisplayName("Should register new user with fixed USER role")
    void testRegister_Successful() {
        when(userRepository.existsByLogin(TEST_LOGIN)).thenReturn(false);
        when(passwordEncoder.encode(RAW_PASSWORD)).thenReturn(ENCODED_PASSWORD);
        when(userRepository.save(any(User.class))).thenReturn(testUser);

        authService.register(registerDTO);

        verify(userRepository).existsByLogin(TEST_LOGIN);
        verify(passwordEncoder).encode(RAW_PASSWORD);
        verify(userRepository).save(argThat(user ->
                user.getLogin().equals(TEST_LOGIN) &&
                        user.getPassword().equals(ENCODED_PASSWORD) &&
                        user.getRole().equals(UserRole.USER)
        ));
    }

    @Test
    @DisplayName("Should normalize login before checking existence and persisting new user")
    void testRegister_NormalizesLogin() {
        RegisterDTO mixedCaseRegisterDTO = new RegisterDTO("  User@Test.COM  ", RAW_PASSWORD);
        when(userRepository.existsByLogin(TEST_LOGIN)).thenReturn(false);
        when(passwordEncoder.encode(RAW_PASSWORD)).thenReturn(ENCODED_PASSWORD);
        when(userRepository.save(any(User.class))).thenReturn(testUser);

        authService.register(mixedCaseRegisterDTO);

        verify(userRepository).existsByLogin(TEST_LOGIN);
        verify(userRepository).save(argThat(user ->
                user.getLogin().equals(TEST_LOGIN) &&
                        user.getPassword().equals(ENCODED_PASSWORD) &&
                        user.getRole().equals(UserRole.USER)
        ));
    }

    @Test
    @DisplayName("Should throw 409 USER_ALREADY_EXISTS when trying to register an existing login")
    void testRegister_UserAlreadyExists() {
        when(userRepository.existsByLogin(TEST_LOGIN)).thenReturn(true);

        assertThatThrownBy(() -> authService.register(registerDTO))
                .isInstanceOf(AppException.class)
                .hasMessage("User already exists")
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(appEx.getErrorCode()).isEqualTo("USER_ALREADY_EXISTS");
                });

        verify(userRepository).existsByLogin(TEST_LOGIN);
        verify(passwordEncoder, never()).encode(anyString());
        verify(userRepository, never()).save(any(User.class));
    }

    // ==================== REFRESH & LOGOUT TESTS ====================

    @Test
    @DisplayName("Should rotate refresh token and return new access and refresh tokens")
    void testRefresh_Successful() {
        when(refreshTokenService.rotateRefreshToken("old-refresh-token"))
                .thenReturn(new RefreshTokenService.RotatedRefreshToken(testUser, "new-refresh-token"));
        when(tokenService.generateToken(testUser)).thenReturn("new-access-token");

        AuthenticationService.AuthTokens result = authService.refresh("old-refresh-token");

        assertThat(result.accessToken()).isEqualTo("new-access-token");
        assertThat(result.refreshToken()).isEqualTo("new-refresh-token");

        verify(refreshTokenService).rotateRefreshToken("old-refresh-token");
        verify(tokenService).generateToken(testUser);
    }

    @Test
    @DisplayName("Should propagate AppException when refresh token rotation fails")
    void testRefresh_InvalidToken() {
        when(refreshTokenService.rotateRefreshToken("bad-token"))
                .thenThrow(new AppException(HttpStatus.UNAUTHORIZED, "INVALID_REFRESH_TOKEN", "Invalid token"));

        assertThatThrownBy(() -> authService.refresh("bad-token"))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
                    assertThat(appEx.getErrorCode()).isEqualTo("INVALID_REFRESH_TOKEN");
                });

        verify(tokenService, never()).generateToken(any());
    }

    @Test
    @DisplayName("Should revoke refresh token on logout")
    void testLogout_Successful() {
        authService.logout("active-refresh-token");

        verify(refreshTokenService).revokeRefreshToken("active-refresh-token");
    }
}
