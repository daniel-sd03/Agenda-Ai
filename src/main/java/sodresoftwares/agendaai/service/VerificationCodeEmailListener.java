package sodresoftwares.agendaai.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import sodresoftwares.agendaai.model.VerificationCodeCreatedEvent;
import sodresoftwares.agendaai.port.EmailSender;

@Component
@Slf4j
@RequiredArgsConstructor
public class VerificationCodeEmailListener {

    private final EmailSender emailSender;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onVerificationCodeCreated(VerificationCodeCreatedEvent event) {
        try {
            switch (event.type()) {
                case EMAIL_VERIFICATION -> emailSender.sendVerificationEmail(event.email(), event.rawCode());
                case PASSWORD_RESET -> emailSender.sendPasswordResetEmail(event.email(), event.rawCode());
            }
        } catch (Exception ex) {
            log.error("Unexpected error while dispatching {} email asynchronously", event.type(), ex);
        }
    }
}
