package sodresoftwares.agendaai.dto;

import sodresoftwares.agendaai.model.business.BrazilianState;

import java.math.BigDecimal;
import java.time.Instant;

public record BusinessResponseDTO(
        String id,
        String name,
        String slug,
        String cpfCnpj,
        String postalCode,
        String city,
        BrazilianState state,
        BigDecimal latitude,
        BigDecimal longitude,
        Integer serviceRadiusKm,
        String timezone,
        Integer visitDurationMinutes,
        Integer reservationHoldMinutes,
        Integer bufferMinutes,
        Integer warrantyDefaultDays,
        String warrantyTerms,
        boolean isActive,
        Instant createdAt,
        Instant updatedAt
) {}
