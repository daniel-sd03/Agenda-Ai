package sodresoftwares.agendaai.model;

import sodresoftwares.agendaai.model.token.VerificationCodeType;

public record VerificationCodeCreatedEvent(
        String email,
        VerificationCodeType type,
        String rawCode
) {}
