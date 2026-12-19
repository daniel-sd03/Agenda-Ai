package sodresoftwares.agendaai.adapter;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;
import sodresoftwares.agendaai.port.EmailSender;

@Component
@Slf4j
public class SmtpEmailSender implements EmailSender {

    private final JavaMailSender mailSender;
    private final String fromAddress;

    public SmtpEmailSender(
            JavaMailSender mailSender,
            @Value("${app.mail.from:no-reply@agendaai.com}") String fromAddress) {
        this.mailSender = mailSender;
        this.fromAddress = fromAddress;
    }

    @Override
    public void sendVerificationEmail(String to, String code) {
        sendEmail(
                to,
                "Agenda-Ai - Código de verificação de e-mail",
                "Olá! Bem-vindo ao Agenda-Ai.\n\n"
                        + "Seu código de verificação de e-mail é: " + code + "\n\n"
                        + "Este código expira em 15 minutos. Se você não solicitou este cadastro, ignore este e-mail.",
                "EMAIL_VERIFICATION"
        );
    }

    @Override
    public void sendPasswordResetEmail(String to, String code) {
        sendEmail(
                to,
                "Agenda-Ai - Código para redefinição de senha",
                "Olá! Recebemos uma solicitação para redefinir a senha da sua conta no Agenda-Ai.\n\n"
                        + "Seu código para redefinição de senha é: " + code + "\n\n"
                        + "Este código expira em 15 minutos. Se você não solicitou esta alteração, ignore este e-mail.",
                "PASSWORD_RESET"
        );
    }

    private void sendEmail(String to, String subject, String body, String emailType) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(fromAddress);
        message.setTo(to);
        message.setSubject(subject);
        message.setText(body);

        try {
            mailSender.send(message);
            log.info("Dispatched {} email successfully", emailType);
        } catch (MailException ex) {
            log.error("Failed to dispatch {} email via SMTP", emailType, ex);
        }
    }
}
