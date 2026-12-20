package sodresoftwares.agendaai.mapper;

import org.springframework.stereotype.Component;
import sodresoftwares.agendaai.dto.TeamMemberResponseDTO;
import sodresoftwares.agendaai.model.team.TeamMember;
import sodresoftwares.agendaai.model.team.TeamPermission;
import sodresoftwares.agendaai.model.user.User;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;

@Component
public class TeamMemberMapper {

    public TeamMemberResponseDTO toResponseDTO(
            TeamMember member,
            User user,
            Collection<TeamPermission> permissions) {
        List<TeamPermission> sortedPermissions = permissions == null
                ? List.of()
                : permissions.stream()
                        .distinct()
                        .sorted(Comparator.comparingInt(Enum::ordinal))
                        .toList();

        return new TeamMemberResponseDTO(
                member.getId(),
                user.getId(),
                user.getLogin(),
                user.getName(),
                user.getPhone(),
                member.getRole(),
                sortedPermissions,
                member.getBasePostalCode(),
                member.getBaseLatitude(),
                member.getBaseLongitude(),
                member.isActive(),
                member.getCreatedAt(),
                member.getUpdatedAt()
        );
    }
}
