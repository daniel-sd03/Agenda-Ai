package sodresoftwares.agendaai.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sodresoftwares.agendaai.infra.exception.AppException;
import sodresoftwares.agendaai.model.team.TeamMember;
import sodresoftwares.agendaai.model.team.TeamMemberPermission;
import sodresoftwares.agendaai.model.team.TeamPermission;
import sodresoftwares.agendaai.model.team.TeamRole;
import sodresoftwares.agendaai.repository.TeamMemberPermissionRepository;
import sodresoftwares.agendaai.repository.TeamMemberRepository;

import java.util.EnumSet;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@Slf4j
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TeamAuthorizationService {

    private final TeamMemberRepository teamMemberRepository;
    private final TeamMemberPermissionRepository teamMemberPermissionRepository;

    public TeamMember requireActiveMembership(String userId) {
        return teamMemberRepository.findActiveWithBusinessAndUserByUserId(userId)
                .orElseThrow(() -> {
                    log.warn("Active business membership not found");
                    return new AppException(
                            HttpStatus.NOT_FOUND,
                            "BUSINESS_NOT_FOUND",
                            "Business not found."
                    );
                });
    }

    public TeamMember requirePermission(String userId, TeamPermission requiredPermission) {
        TeamMember member = requireActiveMembership(userId);
        if (member.getRole() == TeamRole.OWNER) {
            return member;
        }

        boolean hasPermission = teamMemberPermissionRepository
                .existsByIdTeamMemberIdAndIdPermission(member.getId(), requiredPermission);
        if (!hasPermission) {
            log.warn("Access denied: missing team permission {}", requiredPermission);
            throw new AppException(
                    HttpStatus.FORBIDDEN,
                    "INSUFFICIENT_PERMISSIONS",
                    "You do not have permission to perform this action."
            );
        }

        return member;
    }

    public Set<TeamPermission> getEffectivePermissions(TeamMember member) {
        if (member.getRole() == TeamRole.OWNER) {
            return EnumSet.allOf(TeamPermission.class);
        }

        return teamMemberPermissionRepository.findAllByIdTeamMemberId(member.getId()).stream()
                .map(tmp -> tmp.getId().getPermission())
                .collect(Collectors.toCollection(() -> EnumSet.noneOf(TeamPermission.class)));
    }
}
