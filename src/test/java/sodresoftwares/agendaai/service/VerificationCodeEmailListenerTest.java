package sodresoftwares.agendaai.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import sodresoftwares.agendaai.model.VerificationCodeCreatedEvent;
import sodresoftwares.agendaai.model.token.VerificationCodeType;
import sodresoftwares.agendaai.port.EmailSender;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
@DisplayName("VerificationCodeEmailListener Tests")
class VerificationCodeEmailListenerTest {

    @Mock
    private EmailSender emailSender;

    @InjectMocks
    private VerificationCodeEmailListener listener;

    @Test
    @DisplayName("Should dispatch EMAIL_VERIFICATION event to sendVerificationEmail")
    void shouldDispatchVerificationEmailEvent() {
        listener.onVerificationCodeCreated(
                new VerificationCodeCreatedEvent("pro@agendaai.com", VerificationCodeType.EMAIL_VERIFICATION, "123456")
        );

        verify(emailSender).sendVerificationEmail("pro@agendaai.com", "123456");
    }

    @Test
    @DisplayName("Should dispatch PASSWORD_RESET event to sendPasswordResetEmail")
    void shouldDispatchPasswordResetEmailEvent() {
        listener.onVerificationCodeCreated(
                new VerificationCodeCreatedEvent("pro@agendaai.com", VerificationCodeType.PASSWORD_RESET, "654321")
        );

        verify(emailSender).sendPasswordResetEmail("pro@agendaai.com", "654321");
    }

    @Test
    @DisplayName("Should catch unexpected exceptions during async dispatch")
    void shouldHandleUnexpectedErrorsSafely() {
        doThrow(new RuntimeException("Unexpected mail error"))
                .when(emailSender).sendVerificationEmail("pro@agendaai.com", "123456");

        assertThatCode(() -> listener.onVerificationCodeCreated(
                new VerificationCodeCreatedEvent("pro@agendaai.com", VerificationCodeType.EMAIL_VERIFICATION, "123456")
        )).doesNotThrowAnyException();
    }
}
