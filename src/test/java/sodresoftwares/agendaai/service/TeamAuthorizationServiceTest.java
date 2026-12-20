package sodresoftwares.agendaai.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import sodresoftwares.agendaai.infra.exception.AppException;
import sodresoftwares.agendaai.model.business.Business;
import sodresoftwares.agendaai.model.team.TeamMember;
import sodresoftwares.agendaai.model.team.TeamMemberPermission;
import sodresoftwares.agendaai.model.team.TeamMemberPermissionId;
import sodresoftwares.agendaai.model.team.TeamPermission;
import sodresoftwares.agendaai.model.team.TeamRole;
import sodresoftwares.agendaai.model.user.User;
import sodresoftwares.agendaai.repository.TeamMemberPermissionRepository;
import sodresoftwares.agendaai.repository.TeamMemberRepository;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("TeamAuthorizationService Tests")
class TeamAuthorizationServiceTest {

    private static final String OWNER_USER_ID = "owner-user-1";
    private static final String EMP_USER_ID = "emp-user-2";

    @Mock
    private TeamMemberRepository teamMemberRepository;

    @Mock
    private TeamMemberPermissionRepository teamMemberPermissionRepository;

    @InjectMocks
    private TeamAuthorizationService teamAuthorizationService;

    private TeamMember ownerMember;
    private TeamMember attendantMember;

    @BeforeEach
    void setUp() {
        Business business = Business.builder().id("biz-1").slug("clima-frio").isActive(true).build();
        ownerMember = TeamMember.builder()
                .id("tm-owner")
                .business(business)
                .user(User.builder().id(OWNER_USER_ID).build())
                .role(TeamRole.OWNER)
                .isActive(true)
                .build();
        attendantMember = TeamMember.builder()
                .id("tm-attendant")
                .business(business)
                .user(User.builder().id(EMP_USER_ID).build())
                .role(TeamRole.STAFF)
                .isActive(true)
                .build();
    }

    @Test
    @DisplayName("Should return active membership or throw 404 BUSINESS_NOT_FOUND")
    void shouldResolveOrThrowActiveMembership() {
        when(teamMemberRepository.findActiveWithBusinessAndUserByUserId(OWNER_USER_ID))
                .thenReturn(Optional.of(ownerMember));
        when(teamMemberRepository.findActiveWithBusinessAndUserByUserId("unknown"))
                .thenReturn(Optional.empty());

        assertThat(teamAuthorizationService.requireActiveMembership(OWNER_USER_ID)).isEqualTo(ownerMember);

        assertThatThrownBy(() -> teamAuthorizationService.requireActiveMembership("unknown"))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
                    assertThat(appEx.getErrorCode()).isEqualTo("BUSINESS_NOT_FOUND");
                });
    }

    @Test
    @DisplayName("Should allow OWNER unrestricted access without querying permissions table")
    void shouldAllowOwnerWithoutPermissionLookup() {
        when(teamMemberRepository.findActiveWithBusinessAndUserByUserId(OWNER_USER_ID))
                .thenReturn(Optional.of(ownerMember));

        TeamMember result = teamAuthorizationService.requirePermission(OWNER_USER_ID, TeamPermission.TEAM_DELETE);

        assertThat(result).isEqualTo(ownerMember);
        verifyNoInteractions(teamMemberPermissionRepository);
    }

    @Test
    @DisplayName("Should allow non-OWNER member when required permission exists")
    void shouldAllowNonOwnerWithPermission() {
        when(teamMemberRepository.findActiveWithBusinessAndUserByUserId(EMP_USER_ID))
                .thenReturn(Optional.of(attendantMember));
        when(teamMemberPermissionRepository.existsByIdTeamMemberIdAndIdPermission(
                "tm-attendant", TeamPermission.BUSINESS_EDIT
        )).thenReturn(true);

        TeamMember result = teamAuthorizationService.requirePermission(EMP_USER_ID, TeamPermission.BUSINESS_EDIT);

        assertThat(result).isEqualTo(attendantMember);
    }

    @Test
    @DisplayName("Should throw 403 INSUFFICIENT_PERMISSIONS when non-OWNER lacks required permission")
    void shouldRejectNonOwnerWithoutPermission() {
        when(teamMemberRepository.findActiveWithBusinessAndUserByUserId(EMP_USER_ID))
                .thenReturn(Optional.of(attendantMember));
        when(teamMemberPermissionRepository.existsByIdTeamMemberIdAndIdPermission(
                "tm-attendant", TeamPermission.TEAM_CREATE
        )).thenReturn(false);

        assertThatThrownBy(() -> teamAuthorizationService.requirePermission(EMP_USER_ID, TeamPermission.TEAM_CREATE))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(appEx.getErrorCode()).isEqualTo("INSUFFICIENT_PERMISSIONS");
                });
    }

    @Test
    @DisplayName("Should return all TeamPermission values for OWNER and persisted permissions for employees")
    void shouldReturnEffectivePermissions() {
        assertThat(teamAuthorizationService.getEffectivePermissions(ownerMember))
                .containsExactlyInAnyOrder(TeamPermission.values());
        verifyNoInteractions(teamMemberPermissionRepository);

        when(teamMemberPermissionRepository.findAllByIdTeamMemberId("tm-attendant")).thenReturn(List.of(
                TeamMemberPermission.builder()
                        .id(new TeamMemberPermissionId("tm-attendant", TeamPermission.TEAM_VIEW))
                        .build()
        ));

        Set<TeamPermission> empPermissions = teamAuthorizationService.getEffectivePermissions(attendantMember);
        assertThat(empPermissions).containsExactly(TeamPermission.TEAM_VIEW);
    }
}
