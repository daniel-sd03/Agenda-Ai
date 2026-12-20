package sodresoftwares.agendaai.dto;

import jakarta.validation.constraints.NotNull;
import sodresoftwares.agendaai.model.team.TeamPermission;

import java.util.Set;

public record TeamMemberPermissionsUpdateDTO(
        @NotNull(message = "Permissions set is required")
        Set<@NotNull(message = "Permission must not be null") TeamPermission> permissions
) {}
