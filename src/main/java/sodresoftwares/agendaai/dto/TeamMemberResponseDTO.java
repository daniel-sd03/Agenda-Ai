package sodresoftwares.agendaai.dto;

import sodresoftwares.agendaai.model.team.TeamPermission;
import sodresoftwares.agendaai.model.team.TeamRole;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record TeamMemberResponseDTO(
        String id,
        String userId,
        String login,
        String name,
        String phone,
        TeamRole role,
        List<TeamPermission> permissions,
        String basePostalCode,
        BigDecimal baseLatitude,
        BigDecimal baseLongitude,
        boolean isActive,
        Instant createdAt,
        Instant updatedAt
) {}
