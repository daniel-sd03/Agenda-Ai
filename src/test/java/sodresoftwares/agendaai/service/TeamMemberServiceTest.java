package sodresoftwares.agendaai.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import sodresoftwares.agendaai.dto.TeamMemberCreateDTO;
import sodresoftwares.agendaai.dto.TeamMemberPermissionsUpdateDTO;
import sodresoftwares.agendaai.dto.TeamMemberResponseDTO;
import sodresoftwares.agendaai.dto.TeamMemberUpdateDTO;
import sodresoftwares.agendaai.infra.exception.AppException;
import sodresoftwares.agendaai.mapper.TeamMemberMapper;
import sodresoftwares.agendaai.model.business.Business;
import sodresoftwares.agendaai.model.team.TeamMember;
import sodresoftwares.agendaai.model.team.TeamMemberPermission;
import sodresoftwares.agendaai.model.team.TeamMemberPermissionId;
import sodresoftwares.agendaai.model.team.TeamPermission;
import sodresoftwares.agendaai.model.team.TeamRole;
import sodresoftwares.agendaai.model.user.User;
import sodresoftwares.agendaai.model.user.UserRole;
import sodresoftwares.agendaai.repository.RefreshTokenRepository;
import sodresoftwares.agendaai.repository.TeamMemberPermissionRepository;
import sodresoftwares.agendaai.repository.TeamMemberRepository;
import sodresoftwares.agendaai.repository.UserRepository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("TeamMemberService Tests")
class TeamMemberServiceTest {

    private static final String BUSINESS_ID = "biz-1";
    private static final String OWNER_USER_ID = "user-owner";
    private static final String OWNER_MEMBER_ID = "tm-owner";
    private static final String EMP_USER_ID = "user-emp";
    private static final String EMP_MEMBER_ID = "tm-emp";
    private static final String MANAGER_USER_ID = "user-mgr";
    private static final String MANAGER_MEMBER_ID = "tm-mgr";

    @Mock
    private TeamMemberRepository teamMemberRepository;

    @Mock
    private TeamMemberPermissionRepository teamMemberPermissionRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @Mock
    private TeamAuthorizationService teamAuthorizationService;

    @Mock
    private PasswordEncoder passwordEncoder;

    private TeamMemberService teamMemberService;
    private Business business;
    private User ownerUser;
    private TeamMember ownerMember;
    private User employeeUser;
    private TeamMember employeeMember;

    @BeforeEach
    void setUp() {
        teamMemberService = new TeamMemberService(
                teamMemberRepository,
                teamMemberPermissionRepository,
                userRepository,
                refreshTokenRepository,
                teamAuthorizationService,
                passwordEncoder,
                new TeamMemberMapper()
        );

        business = Business.builder()
                .id(BUSINESS_ID)
                .name("Clima Frio")
                .slug("clima-frio")
                .isActive(true)
                .build();

        ownerUser = User.builder()
                .id(OWNER_USER_ID)
                .login("owner@agendaai.com")
                .name("Carlos Dono")
                .role(UserRole.PROFESSIONAL)
                .isActive(true)
                .emailVerified(true)
                .build();

        ownerMember = TeamMember.builder()
                .id(OWNER_MEMBER_ID)
                .business(business)
                .user(ownerUser)
                .role(TeamRole.OWNER)
                .isActive(true)
                .createdAt(Instant.parse("2026-12-01T10:00:00Z"))
                .build();

        employeeUser = User.builder()
                .id(EMP_USER_ID)
                .login("joao@clima-frio.com")
                .name("João Técnico")
                .phone("11988887777")
                .password("$2a$10$existing")
                .role(UserRole.PROFESSIONAL)
                .isActive(true)
                .emailVerified(true)
                .build();

        employeeMember = TeamMember.builder()
                .id(EMP_MEMBER_ID)
                .business(business)
                .user(employeeUser)
                .role(TeamRole.STAFF)
                .isActive(true)
                .createdAt(Instant.parse("2026-12-02T10:00:00Z"))
                .build();
    }

    // ==================== GET MY MEMBERSHIP ====================

    @Test
    @DisplayName("Should return all TeamPermission values in deterministic ordinal order for OWNER in /me")
    void shouldReturnAllPermissionsSortedForOwner() {
        when(teamAuthorizationService.requireActiveMembership(OWNER_USER_ID)).thenReturn(ownerMember);
        when(teamAuthorizationService.getEffectivePermissions(ownerMember))
                .thenReturn(EnumSet.allOf(TeamPermission.class));

        TeamMemberResponseDTO response = teamMemberService.getMyMembership(OWNER_USER_ID);

        assertThat(response.id()).isEqualTo(OWNER_MEMBER_ID);
        assertThat(response.role()).isEqualTo(TeamRole.OWNER);
        assertThat(response.permissions()).containsExactly(TeamPermission.values());
    }

    // ==================== CREATE TEAM MEMBER ====================

    @Test
    @DisplayName("Should always create STAFF with @<slug>.com login, emailVerified=true and empty permissions without touching permission repo")
    void shouldCreateStaffTeamMemberWithEmptyPermissions() {
        TeamMemberCreateDTO dto = new TeamMemberCreateDTO(
                "  Ana Silva  ",
                "  Ana.Silva  ",
                " 11999990000 ",
                "StrongPass123",
                "StrongPass123",
                "01310-100",
                new BigDecimal("-23.561414"),
                new BigDecimal("-46.655881")
        );

        when(teamAuthorizationService.requirePermission(OWNER_USER_ID, TeamPermission.TEAM_CREATE))
                .thenReturn(ownerMember);
        when(userRepository.existsByLogin("ana.silva@clima-frio.com")).thenReturn(false);
        when(passwordEncoder.encode("StrongPass123")).thenReturn("$2a$10$encoded");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User u = invocation.getArgument(0);
            u.setId("new-user-id");
            return u;
        });
        when(teamMemberRepository.save(any(TeamMember.class))).thenAnswer(invocation -> {
            TeamMember tm = invocation.getArgument(0);
            tm.setId("new-tm-id");
            return tm;
        });

        TeamMemberResponseDTO response = teamMemberService.createTeamMember(OWNER_USER_ID, dto);

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(userCaptor.capture());
        User createdUser = userCaptor.getValue();

        assertThat(createdUser.getLogin()).isEqualTo("ana.silva@clima-frio.com");
        assertThat(createdUser.getName()).isEqualTo("Ana Silva");
        assertThat(createdUser.getPhone()).isEqualTo("11999990000");
        assertThat(createdUser.getRole()).isEqualTo(UserRole.PROFESSIONAL);
        assertThat(createdUser.isEmailVerified()).isTrue();
        assertThat(createdUser.isActive()).isTrue();

        assertThat(response.id()).isEqualTo("new-tm-id");
        assertThat(response.login()).isEqualTo("ana.silva@clima-frio.com");
        assertThat(response.role()).isEqualTo(TeamRole.STAFF);
        assertThat(response.basePostalCode()).isEqualTo("01310100");
        assertThat(response.permissions()).isEmpty();

        verifyNoInteractions(teamMemberPermissionRepository);
    }

    @Test
    @DisplayName("Should reject team member creation with 400 PASSWORD_MISMATCH")
    void shouldRejectCreateOnPasswordMismatch() {
        TeamMemberCreateDTO dto = new TeamMemberCreateDTO(
                "Ana", "ana", null, "StrongPass123", "OtherPass456",
                null, null, null
        );
        when(teamAuthorizationService.requirePermission(OWNER_USER_ID, TeamPermission.TEAM_CREATE))
                .thenReturn(ownerMember);

        assertThatThrownBy(() -> teamMemberService.createTeamMember(OWNER_USER_ID, dto))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(appEx.getErrorCode()).isEqualTo("PASSWORD_MISMATCH");
                });

        verifyNoInteractions(userRepository, teamMemberRepository, teamMemberPermissionRepository);
    }

    @Test
    @DisplayName("Should reject duplicate generated login with 409 USER_ALREADY_EXISTS")
    void shouldRejectCreateOnDuplicateGeneratedLogin() {
        TeamMemberCreateDTO dto = new TeamMemberCreateDTO(
                "Ana", "ana", null, "StrongPass123", "StrongPass123",
                null, null, null
        );
        when(teamAuthorizationService.requirePermission(OWNER_USER_ID, TeamPermission.TEAM_CREATE))
                .thenReturn(ownerMember);
        when(userRepository.existsByLogin("ana@clima-frio.com")).thenReturn(true);

        assertThatThrownBy(() -> teamMemberService.createTeamMember(OWNER_USER_ID, dto))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(appEx.getErrorCode()).isEqualTo("USER_ALREADY_EXISTS");
                });

        verify(userRepository, never()).save(any());
        verifyNoInteractions(teamMemberRepository, teamMemberPermissionRepository);
    }

    @Test
    @DisplayName("Should reject non-digit basePostalCode with 400 INVALID_POSTAL_CODE and single coordinate with 400 INVALID_COORDINATES")
    void shouldValidateBasePostalCodeAndCoordinatesOnCreate() {
        when(teamAuthorizationService.requirePermission(OWNER_USER_ID, TeamPermission.TEAM_CREATE))
                .thenReturn(ownerMember);

        TeamMemberCreateDTO badCep = new TeamMemberCreateDTO(
                "Ana", "ana", null, "StrongPass123", "StrongPass123",
                "abc", null, null
        );
        TeamMemberCreateDTO halfCoord = new TeamMemberCreateDTO(
                "Ana", "ana", null, "StrongPass123", "StrongPass123",
                null, new BigDecimal("-23.5"), null
        );

        assertThatThrownBy(() -> teamMemberService.createTeamMember(OWNER_USER_ID, badCep))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> assertThat(((AppException) ex).getErrorCode()).isEqualTo("INVALID_POSTAL_CODE"));

        assertThatThrownBy(() -> teamMemberService.createTeamMember(OWNER_USER_ID, halfCoord))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> assertThat(((AppException) ex).getErrorCode()).isEqualTo("INVALID_COORDINATES"));
    }

    // ==================== LIST & GET ====================

    @Test
    @DisplayName("Should list team members with OWNER first and batch-fetch permissions without N+1")
    void shouldListTeamMembersOrderedWithBatchPermissions() {
        when(teamAuthorizationService.requirePermission(OWNER_USER_ID, TeamPermission.TEAM_VIEW))
                .thenReturn(ownerMember);
        when(teamMemberRepository.findAllWithUserByBusinessId(BUSINESS_ID))
                .thenReturn(List.of(employeeMember, ownerMember));
        when(teamMemberPermissionRepository.findAllByIdTeamMemberIdIn(List.of(EMP_MEMBER_ID)))
                .thenReturn(List.of(
                        TeamMemberPermission.builder()
                                .id(new TeamMemberPermissionId(EMP_MEMBER_ID, TeamPermission.WORKING_HOURS_EDIT))
                                .build()
                ));

        List<TeamMemberResponseDTO> result = teamMemberService.listTeamMembers(OWNER_USER_ID);

        assertThat(result).hasSize(2);
        assertThat(result.get(0).role()).isEqualTo(TeamRole.OWNER);
        assertThat(result.get(0).permissions()).containsExactly(TeamPermission.values());
        assertThat(result.get(1).id()).isEqualTo(EMP_MEMBER_ID);
        assertThat(result.get(1).role()).isEqualTo(TeamRole.STAFF);
        assertThat(result.get(1).permissions()).containsExactly(TeamPermission.WORKING_HOURS_EDIT);
    }

    @Test
    @DisplayName("Should throw 404 TEAM_MEMBER_NOT_FOUND when member belongs to another business")
    void shouldEnforceTenantIsolationOnGetTeamMember() {
        when(teamAuthorizationService.requirePermission(OWNER_USER_ID, TeamPermission.TEAM_VIEW))
                .thenReturn(ownerMember);
        when(teamMemberRepository.findWithUserByIdAndBusinessId("other-biz-member", BUSINESS_ID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> teamMemberService.getTeamMember(OWNER_USER_ID, "other-biz-member"))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
                    assertThat(appEx.getErrorCode()).isEqualTo("TEAM_MEMBER_NOT_FOUND");
                });
    }

    // ==================== UPDATE TEAM MEMBER ====================

    @Test
    @DisplayName("Should update member profile, reset password, revoke tokens and preserve existing permissions untouched")
    void shouldUpdateTeamMemberPreservingExistingPermissions() {
        TeamMemberUpdateDTO dto = new TeamMemberUpdateDTO(
                "João Atualizado",
                "11977776666",
                false,
                "NewStrongPass123",
                "NewStrongPass123",
                "01310-100",
                new BigDecimal("-23.56"),
                new BigDecimal("-46.65")
        );

        when(teamAuthorizationService.requirePermission(OWNER_USER_ID, TeamPermission.TEAM_EDIT))
                .thenReturn(ownerMember);
        when(teamMemberRepository.findWithUserByIdAndBusinessIdForUpdate(EMP_MEMBER_ID, BUSINESS_ID))
                .thenReturn(Optional.of(employeeMember));
        when(passwordEncoder.encode("NewStrongPass123")).thenReturn("$2a$10$newHash");
        when(userRepository.save(employeeUser)).thenReturn(employeeUser);
        when(teamMemberRepository.save(employeeMember)).thenReturn(employeeMember);
        when(teamAuthorizationService.getEffectivePermissions(employeeMember))
                .thenReturn(EnumSet.of(TeamPermission.TEAM_VIEW, TeamPermission.BUSINESS_EDIT));

        TeamMemberResponseDTO response = teamMemberService.updateTeamMember(OWNER_USER_ID, EMP_MEMBER_ID, dto);

        assertThat(employeeUser.getName()).isEqualTo("João Atualizado");
        assertThat(employeeUser.isActive()).isFalse();
        assertThat(employeeUser.getPassword()).isEqualTo("$2a$10$newHash");
        assertThat(employeeMember.isActive()).isFalse();
        assertThat(employeeMember.getRole()).isEqualTo(TeamRole.STAFF);
        assertThat(employeeMember.getBasePostalCode()).isEqualTo("01310100");

        verify(refreshTokenRepository).revokeAllActiveByUserId(EMP_USER_ID);
        verifyNoInteractions(teamMemberPermissionRepository);
        assertThat(response.permissions())
                .containsExactly(TeamPermission.BUSINESS_EDIT, TeamPermission.TEAM_VIEW);
    }

    @Test
    @DisplayName("Should block modifying OWNER (403 CANNOT_MODIFY_OWNER) and self (403 CANNOT_MODIFY_SELF) on update")
    void shouldBlockModifyingOwnerOrSelfOnUpdate() {
        TeamMemberUpdateDTO dto = new TeamMemberUpdateDTO(
                "Novo Nome", null, null, null, null, null, null, null
        );
        TeamMember managerMember = buildManagerMember();

        when(teamAuthorizationService.requirePermission(MANAGER_USER_ID, TeamPermission.TEAM_EDIT))
                .thenReturn(managerMember);
        when(teamMemberRepository.findWithUserByIdAndBusinessIdForUpdate(OWNER_MEMBER_ID, BUSINESS_ID))
                .thenReturn(Optional.of(ownerMember));
        when(teamMemberRepository.findWithUserByIdAndBusinessIdForUpdate(MANAGER_MEMBER_ID, BUSINESS_ID))
                .thenReturn(Optional.of(managerMember));

        assertThatThrownBy(() -> teamMemberService.updateTeamMember(MANAGER_USER_ID, OWNER_MEMBER_ID, dto))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(appEx.getErrorCode()).isEqualTo("CANNOT_MODIFY_OWNER");
                });

        assertThatThrownBy(() -> teamMemberService.updateTeamMember(MANAGER_USER_ID, MANAGER_MEMBER_ID, dto))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(appEx.getErrorCode()).isEqualTo("CANNOT_MODIFY_SELF");
                });
    }

    @Test
    @DisplayName("Should throw 400 PASSWORD_MISMATCH when only newPassword is sent on update")
    void shouldRejectIncompletePasswordResetOnUpdate() {
        TeamMemberUpdateDTO dto = new TeamMemberUpdateDTO(
                null, null, null, "NewStrongPass123", null, null, null, null
        );
        when(teamAuthorizationService.requirePermission(OWNER_USER_ID, TeamPermission.TEAM_EDIT))
                .thenReturn(ownerMember);

        assertThatThrownBy(() -> teamMemberService.updateTeamMember(OWNER_USER_ID, EMP_MEMBER_ID, dto))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(appEx.getErrorCode()).isEqualTo("PASSWORD_MISMATCH");
                });
    }

    // ==================== UPDATE TEAM MEMBER PERMISSIONS ====================

    @Test
    @DisplayName("Should allow OWNER to assign permissions using delete + getReferenceById + saveAll")
    void shouldAllowOwnerToAssignPermissions() {
        TeamMemberPermissionsUpdateDTO dto = new TeamMemberPermissionsUpdateDTO(
                Set.of(TeamPermission.TEAM_VIEW, TeamPermission.BUSINESS_EDIT)
        );
        TeamMember managedRef = TeamMember.builder().id(EMP_MEMBER_ID).build();

        when(teamAuthorizationService.requirePermission(OWNER_USER_ID, TeamPermission.TEAM_EDIT))
                .thenReturn(ownerMember);
        when(teamMemberRepository.findWithUserByIdAndBusinessIdForUpdate(EMP_MEMBER_ID, BUSINESS_ID))
                .thenReturn(Optional.of(employeeMember));
        when(teamAuthorizationService.getEffectivePermissions(employeeMember))
                .thenReturn(EnumSet.noneOf(TeamPermission.class));
        when(teamMemberRepository.getReferenceById(EMP_MEMBER_ID)).thenReturn(managedRef);

        TeamMemberResponseDTO response = teamMemberService.updateTeamMemberPermissions(OWNER_USER_ID, EMP_MEMBER_ID, dto);

        var inOrder = inOrder(teamMemberPermissionRepository, teamMemberRepository);
        inOrder.verify(teamMemberPermissionRepository).deleteAllByTeamMemberId(EMP_MEMBER_ID);
        inOrder.verify(teamMemberRepository).getReferenceById(EMP_MEMBER_ID);
        inOrder.verify(teamMemberPermissionRepository).saveAll(anyList());

        assertThat(response.id()).isEqualTo(EMP_MEMBER_ID);
        assertThat(response.permissions())
                .containsExactly(TeamPermission.BUSINESS_EDIT, TeamPermission.TEAM_VIEW);
    }

    @Test
    @DisplayName("Should allow OWNER to clear all permissions when empty set is provided")
    void shouldAllowOwnerToClearAllPermissions() {
        TeamMemberPermissionsUpdateDTO dto = new TeamMemberPermissionsUpdateDTO(Set.of());

        when(teamAuthorizationService.requirePermission(OWNER_USER_ID, TeamPermission.TEAM_EDIT))
                .thenReturn(ownerMember);
        when(teamMemberRepository.findWithUserByIdAndBusinessIdForUpdate(EMP_MEMBER_ID, BUSINESS_ID))
                .thenReturn(Optional.of(employeeMember));
        when(teamAuthorizationService.getEffectivePermissions(employeeMember))
                .thenReturn(EnumSet.of(TeamPermission.BUSINESS_EDIT));

        TeamMemberResponseDTO response = teamMemberService.updateTeamMemberPermissions(OWNER_USER_ID, EMP_MEMBER_ID, dto);

        verify(teamMemberPermissionRepository).deleteAllByTeamMemberId(EMP_MEMBER_ID);
        verify(teamMemberRepository, never()).getReferenceById(any());
        verify(teamMemberPermissionRepository, never()).saveAll(any());
        assertThat(response.permissions()).isEmpty();
    }

    @Test
    @DisplayName("Should allow STAFF with TEAM_EDIT to grant and revoke permissions they possess")
    void shouldAllowStaffWithTeamEditToManageOwnedPermissions() {
        TeamMember managerMember = buildManagerMember();
        TeamMemberPermissionsUpdateDTO dto = new TeamMemberPermissionsUpdateDTO(
                Set.of(TeamPermission.BUSINESS_EDIT, TeamPermission.TEAM_VIEW)
        );
        TeamMember managedRef = TeamMember.builder().id(EMP_MEMBER_ID).build();

        when(teamAuthorizationService.requirePermission(MANAGER_USER_ID, TeamPermission.TEAM_EDIT))
                .thenReturn(managerMember);
        when(teamMemberRepository.findWithUserByIdAndBusinessIdForUpdate(EMP_MEMBER_ID, BUSINESS_ID))
                .thenReturn(Optional.of(employeeMember));
        when(teamAuthorizationService.getEffectivePermissions(employeeMember))
                .thenReturn(EnumSet.of(TeamPermission.BUSINESS_EDIT, TeamPermission.TEAM_CREATE));
        when(teamAuthorizationService.getEffectivePermissions(managerMember))
                .thenReturn(EnumSet.of(TeamPermission.TEAM_EDIT, TeamPermission.TEAM_VIEW, TeamPermission.TEAM_CREATE));
        when(teamMemberRepository.getReferenceById(EMP_MEMBER_ID)).thenReturn(managedRef);

        TeamMemberResponseDTO response = teamMemberService.updateTeamMemberPermissions(MANAGER_USER_ID, EMP_MEMBER_ID, dto);

        assertThat(response.permissions())
                .containsExactly(TeamPermission.BUSINESS_EDIT, TeamPermission.TEAM_VIEW);
        verify(teamMemberPermissionRepository).deleteAllByTeamMemberId(EMP_MEMBER_ID);
        verify(teamMemberPermissionRepository).saveAll(anyList());
    }

    @Test
    @DisplayName("Should block STAFF from granting or revoking permissions they do not possess (anti-escalation)")
    void shouldBlockPermissionEscalationOnGrantOrRevoke() {
        TeamMember managerMember = buildManagerMember();

        when(teamAuthorizationService.requirePermission(MANAGER_USER_ID, TeamPermission.TEAM_EDIT))
                .thenReturn(managerMember);
        when(teamMemberRepository.findWithUserByIdAndBusinessIdForUpdate(EMP_MEMBER_ID, BUSINESS_ID))
                .thenReturn(Optional.of(employeeMember));
        when(teamAuthorizationService.getEffectivePermissions(managerMember))
                .thenReturn(EnumSet.of(TeamPermission.TEAM_EDIT, TeamPermission.TEAM_VIEW));

        // Attempt to grant BUSINESS_EDIT (not held by manager)
        when(teamAuthorizationService.getEffectivePermissions(employeeMember))
                .thenReturn(EnumSet.noneOf(TeamPermission.class));
        assertThatThrownBy(() -> teamMemberService.updateTeamMemberPermissions(
                MANAGER_USER_ID, EMP_MEMBER_ID, new TeamMemberPermissionsUpdateDTO(Set.of(TeamPermission.BUSINESS_EDIT))
        ))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(appEx.getErrorCode()).isEqualTo("INSUFFICIENT_PERMISSIONS");
                });

        // Attempt to revoke BUSINESS_EDIT (not held by manager)
        when(teamAuthorizationService.getEffectivePermissions(employeeMember))
                .thenReturn(EnumSet.of(TeamPermission.BUSINESS_EDIT));
        assertThatThrownBy(() -> teamMemberService.updateTeamMemberPermissions(
                MANAGER_USER_ID, EMP_MEMBER_ID, new TeamMemberPermissionsUpdateDTO(Set.of())
        ))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(appEx.getErrorCode()).isEqualTo("INSUFFICIENT_PERMISSIONS");
                });

        verifyNoInteractions(teamMemberPermissionRepository);
    }

    @Test
    @DisplayName("Should block updating permissions of OWNER, self or member from another business")
    void shouldBlockInvalidTargetsOnUpdatePermissions() {
        TeamMember managerMember = buildManagerMember();
        TeamMemberPermissionsUpdateDTO dto = new TeamMemberPermissionsUpdateDTO(Set.of(TeamPermission.TEAM_VIEW));

        when(teamAuthorizationService.requirePermission(MANAGER_USER_ID, TeamPermission.TEAM_EDIT))
                .thenReturn(managerMember);
        when(teamMemberRepository.findWithUserByIdAndBusinessIdForUpdate(OWNER_MEMBER_ID, BUSINESS_ID))
                .thenReturn(Optional.of(ownerMember));
        when(teamMemberRepository.findWithUserByIdAndBusinessIdForUpdate(MANAGER_MEMBER_ID, BUSINESS_ID))
                .thenReturn(Optional.of(managerMember));
        when(teamMemberRepository.findWithUserByIdAndBusinessIdForUpdate("other-biz-member", BUSINESS_ID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> teamMemberService.updateTeamMemberPermissions(MANAGER_USER_ID, OWNER_MEMBER_ID, dto))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> assertThat(((AppException) ex).getErrorCode()).isEqualTo("CANNOT_MODIFY_OWNER"));

        assertThatThrownBy(() -> teamMemberService.updateTeamMemberPermissions(MANAGER_USER_ID, MANAGER_MEMBER_ID, dto))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> assertThat(((AppException) ex).getErrorCode()).isEqualTo("CANNOT_MODIFY_SELF"));

        assertThatThrownBy(() -> teamMemberService.updateTeamMemberPermissions(MANAGER_USER_ID, "other-biz-member", dto))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
                    assertThat(appEx.getErrorCode()).isEqualTo("TEAM_MEMBER_NOT_FOUND");
                });

        verifyNoInteractions(teamMemberPermissionRepository);
    }

    // ==================== DELETE TEAM MEMBER ====================

    @Test
    @DisplayName("Should soft-delete team member and user and revoke all active refresh tokens")
    void shouldSoftDeleteTeamMemberAndRevokeRefreshTokens() {
        when(teamAuthorizationService.requirePermission(OWNER_USER_ID, TeamPermission.TEAM_DELETE))
                .thenReturn(ownerMember);
        when(teamMemberRepository.findWithUserByIdAndBusinessIdForUpdate(EMP_MEMBER_ID, BUSINESS_ID))
                .thenReturn(Optional.of(employeeMember));

        teamMemberService.deleteTeamMember(OWNER_USER_ID, EMP_MEMBER_ID);

        assertThat(employeeMember.isActive()).isFalse();
        assertThat(employeeUser.isActive()).isFalse();
        assertThat(employeeUser.getDeletedAt()).isNotNull();
        verify(userRepository).save(employeeUser);
        verify(teamMemberRepository).save(employeeMember);
        verify(refreshTokenRepository).revokeAllActiveByUserId(EMP_USER_ID);
    }

    @Test
    @DisplayName("Should block deleting OWNER with 403 CANNOT_MODIFY_OWNER")
    void shouldBlockDeletingOwner() {
        when(teamAuthorizationService.requirePermission(OWNER_USER_ID, TeamPermission.TEAM_DELETE))
                .thenReturn(ownerMember);
        when(teamMemberRepository.findWithUserByIdAndBusinessIdForUpdate(OWNER_MEMBER_ID, BUSINESS_ID))
                .thenReturn(Optional.of(ownerMember));

        assertThatThrownBy(() -> teamMemberService.deleteTeamMember(OWNER_USER_ID, OWNER_MEMBER_ID))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(appEx.getErrorCode()).isEqualTo("CANNOT_MODIFY_OWNER");
                });

        verifyNoInteractions(refreshTokenRepository);
    }

    private TeamMember buildManagerMember() {
        return TeamMember.builder()
                .id(MANAGER_MEMBER_ID)
                .business(business)
                .user(User.builder().id(MANAGER_USER_ID).name("Gerente").build())
                .role(TeamRole.STAFF)
                .isActive(true)
                .build();
    }
}
