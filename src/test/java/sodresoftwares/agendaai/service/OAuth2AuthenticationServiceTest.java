package sodresoftwares.agendaai.service;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import sodresoftwares.agendaai.infra.exception.AppException;
import sodresoftwares.agendaai.model.user.User;
import sodresoftwares.agendaai.model.user.UserRole;
import sodresoftwares.agendaai.repository.UserRepository;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("OAuth2AuthenticationService Tests")
class OAuth2AuthenticationServiceTest {

    private static final String EMAIL = "user@example.com";
    private static final String RAW_EMAIL = "  User@Example.COM  ";
    private static final String GOOGLE_ID = "1234567890";
    private static final String FULL_NAME = "  Jane Doe  ";
    private static final String RAW_REFRESH_TOKEN = "opaque-refresh-token";

    @Mock
    private UserRepository userRepository;

    @Mock
    private RefreshTokenService refreshTokenService;

    @Mock
    private PasswordEncoder passwordEncoder;

    @InjectMocks
    private OAuth2AuthenticationService oAuth2AuthenticationService;

    @AfterEach
    void tearDown() {
        MDC.clear();
    }

    @Test
    @DisplayName("Scenario 1: Should sync normalized email for existing Google user when email changed")
    void authenticateWithGoogle_ExistingGoogleUser_EmailChanged() {
        User existingUser = User.builder()
                .id("user-1")
                .login("old-email@example.com")
                .name("Jane Doe")
                .googleId(GOOGLE_ID)
                .role(UserRole.PROFESSIONAL)
                .emailVerified(true)
                .build();

        when(userRepository.findByGoogleId(GOOGLE_ID)).thenReturn(Optional.of(existingUser));
        when(userRepository.saveAndFlush(existingUser)).thenReturn(existingUser);
        when(refreshTokenService.createRefreshToken(existingUser)).thenReturn(RAW_REFRESH_TOKEN);

        String result = oAuth2AuthenticationService.authenticateWithGoogle(RAW_EMAIL, GOOGLE_ID, FULL_NAME);

        assertThat(result).isEqualTo(RAW_REFRESH_TOKEN);
        assertThat(existingUser.getLogin()).isEqualTo(EMAIL);
        verify(userRepository, never()).findByLogin(any());
        verify(userRepository).saveAndFlush(existingUser);
        verify(refreshTokenService).createRefreshToken(existingUser);
    }

    @Test
    @DisplayName("Scenario 1: Should skip saveAndFlush when existing Google user email is already synced")
    void authenticateWithGoogle_ExistingGoogleUser_EmailUnchanged() {
        User existingUser = User.builder()
                .id("user-1")
                .login(EMAIL)
                .name("Jane Doe")
                .googleId(GOOGLE_ID)
                .role(UserRole.PROFESSIONAL)
                .emailVerified(true)
                .build();

        when(userRepository.findByGoogleId(GOOGLE_ID)).thenReturn(Optional.of(existingUser));
        when(refreshTokenService.createRefreshToken(existingUser)).thenReturn(RAW_REFRESH_TOKEN);

        String result = oAuth2AuthenticationService.authenticateWithGoogle(RAW_EMAIL, GOOGLE_ID, FULL_NAME);

        assertThat(result).isEqualTo(RAW_REFRESH_TOKEN);
        verify(userRepository, never()).findByLogin(any());
        verify(userRepository, never()).saveAndFlush(any());
        verify(refreshTokenService).createRefreshToken(existingUser);
    }

    @Test
    @DisplayName("Scenario 2: Should link Google ID and mark email verified for existing standard user")
    void authenticateWithGoogle_LinkExistingUserByEmail() {
        User standardUser = User.builder()
                .id("user-2")
                .login(EMAIL)
                .name("Jane Doe")
                .googleId(null)
                .role(UserRole.PROFESSIONAL)
                .emailVerified(false)
                .build();

        when(userRepository.findByGoogleId(GOOGLE_ID)).thenReturn(Optional.empty());
        when(userRepository.findByLogin(EMAIL)).thenReturn(Optional.of(standardUser));
        when(userRepository.saveAndFlush(standardUser)).thenReturn(standardUser);
        when(refreshTokenService.createRefreshToken(standardUser)).thenReturn(RAW_REFRESH_TOKEN);

        String result = oAuth2AuthenticationService.authenticateWithGoogle(RAW_EMAIL, " " + GOOGLE_ID + " ", FULL_NAME);

        assertThat(result).isEqualTo(RAW_REFRESH_TOKEN);
        assertThat(standardUser.getGoogleId()).isEqualTo(GOOGLE_ID);
        assertThat(standardUser.isEmailVerified()).isTrue();
        verify(userRepository).saveAndFlush(standardUser);
        verify(refreshTokenService).createRefreshToken(standardUser);
    }

    @Test
    @DisplayName("Scenario 3: Should provision new PROFESSIONAL user with Google name, emailVerified=true and saveAndFlush before creating refresh token")
    void authenticateWithGoogle_ProvisionNewUser() {
        when(userRepository.findByGoogleId(GOOGLE_ID)).thenReturn(Optional.empty());
        when(userRepository.findByLogin(EMAIL)).thenReturn(Optional.empty());
        when(passwordEncoder.encode(anyString())).thenReturn("$2a$10$encodedRandomPassword");

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        when(userRepository.saveAndFlush(userCaptor.capture())).thenAnswer(invocation -> {
            User user = invocation.getArgument(0);
            user.setId("generated-user-id");
            return user;
        });
        when(refreshTokenService.createRefreshToken(any(User.class))).thenReturn(RAW_REFRESH_TOKEN);

        String result = oAuth2AuthenticationService.authenticateWithGoogle(RAW_EMAIL, GOOGLE_ID, FULL_NAME);

        assertThat(result).isEqualTo(RAW_REFRESH_TOKEN);
        User newUser = userCaptor.getValue();
        assertThat(newUser.getLogin()).isEqualTo(EMAIL);
        assertThat(newUser.getName()).isEqualTo("Jane Doe");
        assertThat(newUser.getGoogleId()).isEqualTo(GOOGLE_ID);
        assertThat(newUser.getRole()).isEqualTo(UserRole.PROFESSIONAL);
        assertThat(newUser.isActive()).isTrue();
        assertThat(newUser.isEmailVerified()).isTrue();
        assertThat(newUser.isTutorialCompleted()).isFalse();
        assertThat(newUser.getPassword()).isEqualTo("$2a$10$encodedRandomPassword");

        var inOrder = inOrder(userRepository, refreshTokenService);
        inOrder.verify(userRepository).saveAndFlush(newUser);
        inOrder.verify(refreshTokenService).createRefreshToken(newUser);
    }

    @Test
    @DisplayName("Scenario 3: Should fallback to email local part when Google profile name is missing or blank")
    void authenticateWithGoogle_ProvisionNewUser_FallbackNameFromEmail() {
        when(userRepository.findByGoogleId(GOOGLE_ID)).thenReturn(Optional.empty());
        when(userRepository.findByLogin(EMAIL)).thenReturn(Optional.empty());
        when(passwordEncoder.encode(anyString())).thenReturn("$2a$10$encodedRandomPassword");

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        when(userRepository.saveAndFlush(userCaptor.capture())).thenAnswer(invocation -> {
            User user = invocation.getArgument(0);
            user.setId("generated-user-id");
            return user;
        });
        when(refreshTokenService.createRefreshToken(any(User.class))).thenReturn(RAW_REFRESH_TOKEN);

        oAuth2AuthenticationService.authenticateWithGoogle(RAW_EMAIL, GOOGLE_ID, "   ");

        User newUser = userCaptor.getValue();
        assertThat(newUser.getName()).isEqualTo("user");
        assertThat(newUser.isEmailVerified()).isTrue();
        assertThat(newUser.getRole()).isEqualTo(UserRole.PROFESSIONAL);
    }

    @Test
    @DisplayName("Should throw 400 INVALID_OAUTH2_PROFILE when email or googleId is null or blank")
    void authenticateWithGoogle_InvalidProfile() {
        assertThatThrownBy(() -> oAuth2AuthenticationService.authenticateWithGoogle(null, GOOGLE_ID, FULL_NAME))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(appEx.getErrorCode()).isEqualTo("INVALID_OAUTH2_PROFILE");
                });

        assertThatThrownBy(() -> oAuth2AuthenticationService.authenticateWithGoogle(EMAIL, "   ", FULL_NAME))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(appEx.getErrorCode()).isEqualTo("INVALID_OAUTH2_PROFILE");
                });

        verifyNoInteractions(userRepository, refreshTokenService, passwordEncoder);
    }

    @Test
    @DisplayName("Should throw 403 ACCOUNT_DISABLED when existing OAuth2 user is inactive")
    void authenticateWithGoogle_InactiveAccountBlocked() {
        User inactiveUser = User.builder()
                .id("user-inactive")
                .login(EMAIL)
                .name("Jane Doe")
                .googleId(GOOGLE_ID)
                .role(UserRole.PROFESSIONAL)
                .isActive(false)
                .emailVerified(true)
                .build();

        when(userRepository.findByGoogleId(GOOGLE_ID)).thenReturn(Optional.of(inactiveUser));

        assertThatThrownBy(() -> oAuth2AuthenticationService.authenticateWithGoogle(RAW_EMAIL, GOOGLE_ID, FULL_NAME))
                .isInstanceOf(AppException.class)
                .hasMessage("Account is disabled.")
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(appEx.getErrorCode()).isEqualTo("ACCOUNT_DISABLED");
                });

        verifyNoInteractions(refreshTokenService);
    }

    @Test
    @DisplayName("Should throw 403 ACCOUNT_DISABLED when existing OAuth2 user is soft-deleted")
    void authenticateWithGoogle_SoftDeletedAccountBlocked() {
        User deletedUser = User.builder()
                .id("user-deleted")
                .login(EMAIL)
                .name("Jane Doe")
                .googleId(GOOGLE_ID)
                .role(UserRole.PROFESSIONAL)
                .isActive(true)
                .deletedAt(Instant.parse("2026-12-01T10:00:00Z"))
                .emailVerified(true)
                .build();

        when(userRepository.findByGoogleId(GOOGLE_ID)).thenReturn(Optional.of(deletedUser));

        assertThatThrownBy(() -> oAuth2AuthenticationService.authenticateWithGoogle(RAW_EMAIL, GOOGLE_ID, FULL_NAME))
                .isInstanceOf(AppException.class)
                .hasMessage("Account is disabled.")
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(appEx.getErrorCode()).isEqualTo("ACCOUNT_DISABLED");
                });

        verifyNoInteractions(refreshTokenService);
    }
}
