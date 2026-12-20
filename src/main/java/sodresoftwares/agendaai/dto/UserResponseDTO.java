package sodresoftwares.agendaai.dto;

import sodresoftwares.agendaai.model.user.UserRole;

import java.time.Instant;

public record UserResponseDTO(
        String id,
        String login,
        String name,
        String phone,
        UserRole role,
        boolean emailVerified,
        boolean tutorialCompleted,
        boolean lgpdAccepted,
        String acceptedLgpdVersion,
        Instant createdAt
) {}
