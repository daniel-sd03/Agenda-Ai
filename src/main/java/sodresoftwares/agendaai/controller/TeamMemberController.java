package sodresoftwares.agendaai.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import sodresoftwares.agendaai.dto.TeamMemberCreateDTO;
import sodresoftwares.agendaai.dto.TeamMemberPermissionsUpdateDTO;
import sodresoftwares.agendaai.dto.TeamMemberResponseDTO;
import sodresoftwares.agendaai.dto.TeamMemberUpdateDTO;
import sodresoftwares.agendaai.infra.exception.AppException;
import sodresoftwares.agendaai.model.user.User;
import sodresoftwares.agendaai.service.TeamMemberService;

import java.util.List;

@RestController
@RequestMapping("/businesses/me/team-members")
@RequiredArgsConstructor
public class TeamMemberController {

    private final TeamMemberService teamMemberService;

    @GetMapping("/me")
    public ResponseEntity<TeamMemberResponseDTO> getMyMembership(@AuthenticationPrincipal User authenticatedUser) {
        User user = requireAuthenticatedUser(authenticatedUser);
        return ResponseEntity.ok(teamMemberService.getMyMembership(user.getId()));
    }

    @PostMapping
    public ResponseEntity<TeamMemberResponseDTO> createTeamMember(
            @AuthenticationPrincipal User authenticatedUser,
            @RequestBody @Valid TeamMemberCreateDTO data) {
        User user = requireAuthenticatedUser(authenticatedUser);
        TeamMemberResponseDTO created = teamMemberService.createTeamMember(user.getId(), data);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping
    public ResponseEntity<List<TeamMemberResponseDTO>> listTeamMembers(
            @AuthenticationPrincipal User authenticatedUser) {
        User user = requireAuthenticatedUser(authenticatedUser);
        return ResponseEntity.ok(teamMemberService.listTeamMembers(user.getId()));
    }

    @GetMapping("/{memberId}")
    public ResponseEntity<TeamMemberResponseDTO> getTeamMember(
            @AuthenticationPrincipal User authenticatedUser,
            @PathVariable String memberId) {
        User user = requireAuthenticatedUser(authenticatedUser);
        return ResponseEntity.ok(teamMemberService.getTeamMember(user.getId(), memberId));
    }

    @PutMapping("/{memberId}")
    public ResponseEntity<TeamMemberResponseDTO> updateTeamMember(
            @AuthenticationPrincipal User authenticatedUser,
            @PathVariable String memberId,
            @RequestBody @Valid TeamMemberUpdateDTO data) {
        User user = requireAuthenticatedUser(authenticatedUser);
        return ResponseEntity.ok(teamMemberService.updateTeamMember(user.getId(), memberId, data));
    }

    @PutMapping("/{memberId}/permissions")
    public ResponseEntity<TeamMemberResponseDTO> updateTeamMemberPermissions(
            @AuthenticationPrincipal User authenticatedUser,
            @PathVariable String memberId,
            @RequestBody @Valid TeamMemberPermissionsUpdateDTO data) {
        User user = requireAuthenticatedUser(authenticatedUser);
        return ResponseEntity.ok(teamMemberService.updateTeamMemberPermissions(user.getId(), memberId, data));
    }

    @DeleteMapping("/{memberId}")
    public ResponseEntity<Void> deleteTeamMember(
            @AuthenticationPrincipal User authenticatedUser,
            @PathVariable String memberId) {
        User user = requireAuthenticatedUser(authenticatedUser);
        teamMemberService.deleteTeamMember(user.getId(), memberId);
        return ResponseEntity.noContent().build();
    }

    private User requireAuthenticatedUser(User authenticatedUser) {
        if (authenticatedUser == null || authenticatedUser.getId() == null) {
            throw new AppException(
                    HttpStatus.UNAUTHORIZED,
                    "UNAUTHORIZED",
                    "Authentication is required to access this resource."
            );
        }
        return authenticatedUser;
    }
}
