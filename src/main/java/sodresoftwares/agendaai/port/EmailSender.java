package sodresoftwares.agendaai.port;

public interface EmailSender {

    void sendVerificationEmail(String to, String code);

    void sendPasswordResetEmail(String to, String code);
}
