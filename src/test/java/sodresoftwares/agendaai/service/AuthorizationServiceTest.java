package sodresoftwares.agendaai.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import sodresoftwares.agendaai.model.user.User;
import sodresoftwares.agendaai.repository.UserRepository;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("AuthorizationService Tests")
class AuthorizationServiceTest {

    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private AuthorizationService authorizationService;

    @Test
    @DisplayName("Should load user by username successfully")
    void shouldLoadUserByUsernameSuccessfully() {
        String login = "admin@test.com";
        User mockUser = User.builder().login(login).build();
        when(userRepository.findByLogin(login)).thenReturn(Optional.of(mockUser));

        UserDetails result = authorizationService.loadUserByUsername(login);

        assertThat(result).isNotNull();
        assertThat(result.getUsername()).isEqualTo(login);
        verify(userRepository).findByLogin(login);
    }

    @Test
    @DisplayName("Should normalize username before querying repository")
    void shouldNormalizeUsernameBeforeLookup() {
        String rawLogin = "  Admin@Test.COM  ";
        String normalizedLogin = "admin@test.com";
        User mockUser = User.builder().login(normalizedLogin).build();
        when(userRepository.findByLogin(normalizedLogin)).thenReturn(Optional.of(mockUser));

        UserDetails result = authorizationService.loadUserByUsername(rawLogin);

        assertThat(result).isNotNull();
        assertThat(result.getUsername()).isEqualTo(normalizedLogin);
        verify(userRepository).findByLogin(normalizedLogin);
    }

    @Test
    @DisplayName("Should throw UsernameNotFoundException when user does not exist")
    void shouldThrowExceptionWhenUserNotFound() {
        String login = "nonexistent@test.com";
        when(userRepository.findByLogin(login)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authorizationService.loadUserByUsername(login))
                .isInstanceOf(UsernameNotFoundException.class)
                .hasMessage("User not found");

        verify(userRepository).findByLogin(login);
    }

    @Test
    @DisplayName("Should throw UsernameNotFoundException defensively when username is null or blank")
    void shouldThrowExceptionWhenUsernameIsNullOrBlank() {
        assertThatThrownBy(() -> authorizationService.loadUserByUsername(null))
                .isInstanceOf(UsernameNotFoundException.class)
                .hasMessage("User not found");

        assertThatThrownBy(() -> authorizationService.loadUserByUsername("   "))
                .isInstanceOf(UsernameNotFoundException.class)
                .hasMessage("User not found");

        verifyNoInteractions(userRepository);
    }
}
