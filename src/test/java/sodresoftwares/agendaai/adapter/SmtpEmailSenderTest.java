package sodresoftwares.agendaai.adapter;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
@DisplayName("SmtpEmailSender Tests")
class SmtpEmailSenderTest {

    private static final String FROM_ADDRESS = "no-reply@agendaai.com";

    @Mock
    private JavaMailSender mailSender;

    private SmtpEmailSender smtpEmailSender;

    @BeforeEach
    void setUp() {
        smtpEmailSender = new SmtpEmailSender(mailSender, FROM_ADDRESS);
    }

    @Test
    @DisplayName("Should send verification email in Portuguese with Agenda-Ai branding, 15-minute expiry and 6-digit code")
    void shouldSendVerificationEmail() {
        smtpEmailSender.sendVerificationEmail("pro@agendaai.com", "123456");

        ArgumentCaptor<SimpleMailMessage> captor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(captor.capture());

        SimpleMailMessage message = captor.getValue();
        assertThat(message.getFrom()).isEqualTo(FROM_ADDRESS);
        assertThat(message.getTo()).containsExactly("pro@agendaai.com");
        assertThat(message.getSubject()).isEqualTo("Agenda-Ai - Código de verificação de e-mail");
        assertThat(message.getText())
                .contains("Agenda-Ai")
                .contains("123456")
                .contains("15 minutos");
    }

    @Test
    @DisplayName("Should send password reset email in Portuguese with Agenda-Ai branding, 15-minute expiry and 6-digit code")
    void shouldSendPasswordResetEmail() {
        smtpEmailSender.sendPasswordResetEmail("pro@agendaai.com", "654321");

        ArgumentCaptor<SimpleMailMessage> captor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(captor.capture());

        SimpleMailMessage message = captor.getValue();
        assertThat(message.getFrom()).isEqualTo(FROM_ADDRESS);
        assertThat(message.getTo()).containsExactly("pro@agendaai.com");
        assertThat(message.getSubject()).isEqualTo("Agenda-Ai - Código para redefinição de senha");
        assertThat(message.getText())
                .contains("Agenda-Ai")
                .contains("654321")
                .contains("15 minutos");
    }

    @Test
    @DisplayName("Should catch MailException gracefully without propagating failure")
    void shouldHandleMailExceptionGracefully() {
        doThrow(new MailSendException("SMTP timeout"))
                .when(mailSender).send(any(SimpleMailMessage.class));

        assertThatCode(() -> smtpEmailSender.sendVerificationEmail("pro@agendaai.com", "123456"))
                .doesNotThrowAnyException();
    }
}
