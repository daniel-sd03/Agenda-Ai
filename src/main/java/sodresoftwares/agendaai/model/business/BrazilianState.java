package sodresoftwares.agendaai.model.business;

import java.util.Locale;
import java.util.Optional;

public enum BrazilianState {
    AC, AL, AP, AM, BA, CE, DF, ES, GO,
    MA, MT, MS, MG, PA, PB, PR, PE, PI,
    RJ, RN, RS, RO, RR, SC, SP, SE, TO;

    public static Optional<BrazilianState> fromCode(String rawState) {
        if (rawState == null || rawState.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(BrazilianState.valueOf(rawState.trim().toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }
    }
}
