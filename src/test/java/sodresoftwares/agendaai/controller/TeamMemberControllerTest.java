package sodresoftwares.agendaai.controller;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.security.autoconfigure.SecurityAutoConfiguration;
import org.springframework.boot.security.oauth2.client.autoconfigure.OAuth2ClientAutoConfiguration;
import org.springframework.boot.security.oauth2.client.autoconfigure.servlet.OAuth2ClientWebSecurityAutoConfiguration;
import org.springframework.boot.test.autoconfigure.json.AutoConfigureJsonTesters;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.json.JacksonTester;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import sodresoftwares.agendaai.dto.TeamMemberCreateDTO;
import sodresoftwares.agendaai.dto.TeamMemberPermissionsUpdateDTO;
import sodresoftwares.agendaai.dto.TeamMemberResponseDTO;
import sodresoftwares.agendaai.dto.TeamMemberUpdateDTO;
import sodresoftwares.agendaai.infra.config.WebMvcConfig;
import sodresoftwares.agendaai.infra.exception.AppException;
import sodresoftwares.agendaai.infra.exception.GlobalExceptionHandler;
import sodresoftwares.agendaai.infra.security.EmailVerificationInterceptor;
import sodresoftwares.agendaai.infra.security.LgpdConsentInterceptor;
import sodresoftwares.agendaai.infra.security.SecurityFilter;
import sodresoftwares.agendaai.model.team.TeamPermission;
import sodresoftwares.agendaai.model.team.TeamRole;
import sodresoftwares.agendaai.model.user.User;
import sodresoftwares.agendaai.model.user.UserRole;
import sodresoftwares.agendaai.service.TeamMemberService;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(
        controllers = TeamMemberController.class,
        excludeFilters = @ComponentScan.Filter(
                type = FilterType.ASSIGNABLE_TYPE,
                classes = {
                        SecurityFilter.class,
                        WebMvcConfig.class,
                        EmailVerificationInterceptor.class,
                        LgpdConsentInterceptor.class
                }
        ),
        excludeAutoConfiguration = {
                SecurityAutoConfiguration.class,
                OAuth2ClientAutoConfiguration.class,
                OAuth2ClientWebSecurityAutoConfiguration.class
        }
)
@ActiveProfiles("test")
@AutoConfigureMockMvc(addFilters = false)
@AutoConfigureJsonTesters
@Import({
        GlobalExceptionHandler.class,
        TeamMemberControllerTest.AuthenticationPrincipalResolverConfig.class
})
@DisplayName("TeamMemberController Tests")
class TeamMemberControllerTest {

    private static final String USER_ID = "user-owner";
    private static final String MEMBER_ID = "tm-123";
    private static final Instant CREATED_AT = Instant.parse("2026-12-20T12:00:00Z");

    @TestConfiguration
    static class AuthenticationPrincipalResolverConfig implements WebMvcConfigurer {
        @Override
        public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
            resolvers.add(new AuthenticationPrincipalArgumentResolver());
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JacksonTester<Object> jsonTester;

    @MockitoBean
    private TeamMemberService teamMemberService;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("GET /me should return 200 OK with authenticated member profile and effective permissions")
    void shouldGetMyMembershipSuccessfully() throws Exception {
        authenticateAsProfessional();
        TeamMemberResponseDTO response = new TeamMemberResponseDTO(
                "tm-owner", USER_ID, "owner@agendaai.com", "Carlos Dono", null,
                TeamRole.OWNER, List.of(TeamPermission.values()),
                null, null, null, true, CREATED_AT, null
        );
        when(teamMemberService.getMyMembership(USER_ID)).thenReturn(response);

        mockMvc.perform(get("/businesses/me/team-members/me"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role", is("OWNER")))
                .andExpect(jsonPath("$.permissions", hasSize(TeamPermission.values().length)));
    }

    @Test
    @DisplayName("POST should create STAFF team member with empty permissions and return 201 Created")
    void shouldCreateTeamMemberSuccessfully() throws Exception {
        authenticateAsProfessional();
        TeamMemberCreateDTO dto = new TeamMemberCreateDTO(
                "Ana Silva", "ana.silva", "11999990000",
                "StrongPass123", "StrongPass123",
                null, null, null
        );
        when(teamMemberService.createTeamMember(eq(USER_ID), any(TeamMemberCreateDTO.class)))
                .thenReturn(buildStaffResponse(List.of()));

        mockMvc.perform(post("/businesses/me/team-members")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonTester.write(dto).getJson()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id", is(MEMBER_ID)))
                .andExpect(jsonPath("$.login", is("ana.silva@clima-frio.com")))
                .andExpect(jsonPath("$.role", is("STAFF")))
                .andExpect(jsonPath("$.permissions", hasSize(0)));
    }

    @Test
    @DisplayName("POST should return 400 VALIDATION_ERROR when username format is invalid")
    void shouldReturn400WhenUsernameIsInvalid() throws Exception {
        authenticateAsProfessional();
        TeamMemberCreateDTO invalidDto = new TeamMemberCreateDTO(
                "Ana Silva", "ana@invalid", null,
                "StrongPass123", "StrongPass123",
                null, null, null
        );

        mockMvc.perform(post("/businesses/me/team-members")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonTester.write(invalidDto).getJson()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode", is("VALIDATION_ERROR")));

        verifyNoInteractions(teamMemberService);
    }

    @Test
    @DisplayName("GET should list team members and return 200 OK")
    void shouldListTeamMembersSuccessfully() throws Exception {
        authenticateAsProfessional();
        when(teamMemberService.listTeamMembers(USER_ID))
                .thenReturn(List.of(buildStaffResponse(List.of(TeamPermission.TEAM_VIEW))));

        mockMvc.perform(get("/businesses/me/team-members"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id", is(MEMBER_ID)))
                .andExpect(jsonPath("$[0].role", is("STAFF")));
    }

    @Test
    @DisplayName("GET /{memberId} should return 404 TEAM_MEMBER_NOT_FOUND when member is not in business")
    void shouldReturn404WhenTeamMemberNotFound() throws Exception {
        authenticateAsProfessional();
        when(teamMemberService.getTeamMember(USER_ID, "unknown"))
                .thenThrow(new AppException(HttpStatus.NOT_FOUND, "TEAM_MEMBER_NOT_FOUND", "Not found."));

        mockMvc.perform(get("/businesses/me/team-members/unknown"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode", is("TEAM_MEMBER_NOT_FOUND")));
    }

    @Test
    @DisplayName("PUT /{memberId} should update team member profile and return 200 OK")
    void shouldUpdateTeamMemberSuccessfully() throws Exception {
        authenticateAsProfessional();
        TeamMemberUpdateDTO dto = new TeamMemberUpdateDTO(
                "Ana Atualizada", null, true,
                null, null, null, null, null
        );
        when(teamMemberService.updateTeamMember(eq(USER_ID), eq(MEMBER_ID), any(TeamMemberUpdateDTO.class)))
                .thenReturn(buildStaffResponse(List.of(TeamPermission.TEAM_VIEW)));

        mockMvc.perform(put("/businesses/me/team-members/{memberId}", MEMBER_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonTester.write(dto).getJson()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id", is(MEMBER_ID)))
                .andExpect(jsonPath("$.permissions", hasSize(1)));
    }

    @Test
    @DisplayName("PUT /{memberId} should return 403 CANNOT_MODIFY_OWNER when trying to edit OWNER")
    void shouldReturn403WhenUpdatingOwner() throws Exception {
        authenticateAsProfessional();
        TeamMemberUpdateDTO dto = new TeamMemberUpdateDTO(
                "Novo Nome", null, null, null, null, null, null, null
        );
        when(teamMemberService.updateTeamMember(eq(USER_ID), eq("tm-owner"), any(TeamMemberUpdateDTO.class)))
                .thenThrow(new AppException(HttpStatus.FORBIDDEN, "CANNOT_MODIFY_OWNER", "Cannot modify owner."));

        mockMvc.perform(put("/businesses/me/team-members/{memberId}", "tm-owner")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonTester.write(dto).getJson()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode", is("CANNOT_MODIFY_OWNER")));
    }

    // ==================== PUT /{memberId}/permissions ====================

    @Test
    @DisplayName("PUT /{memberId}/permissions should update permissions and return 200 OK")
    void shouldUpdateTeamMemberPermissionsSuccessfully() throws Exception {
        authenticateAsProfessional();
        TeamMemberPermissionsUpdateDTO dto = new TeamMemberPermissionsUpdateDTO(
                Set.of(TeamPermission.BUSINESS_EDIT, TeamPermission.TEAM_VIEW)
        );
        when(teamMemberService.updateTeamMemberPermissions(
                eq(USER_ID), eq(MEMBER_ID), any(TeamMemberPermissionsUpdateDTO.class)
        )).thenReturn(buildStaffResponse(List.of(TeamPermission.BUSINESS_EDIT, TeamPermission.TEAM_VIEW)));

        mockMvc.perform(put("/businesses/me/team-members/{memberId}/permissions", MEMBER_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonTester.write(dto).getJson()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id", is(MEMBER_ID)))
                .andExpect(jsonPath("$.permissions", hasSize(2)))
                .andExpect(jsonPath("$.permissions[0]", is("BUSINESS_EDIT")))
                .andExpect(jsonPath("$.permissions[1]", is("TEAM_VIEW")));
    }

    @Test
    @DisplayName("PUT /{memberId}/permissions should return 400 when permissions is null or contains null element")
    void shouldReturn400WhenPermissionsPayloadInvalid() throws Exception {
        authenticateAsProfessional();

        mockMvc.perform(put("/businesses/me/team-members/{memberId}/permissions", MEMBER_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode", is("VALIDATION_ERROR")));

        mockMvc.perform(put("/businesses/me/team-members/{memberId}/permissions", MEMBER_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"permissions\":[null]}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(teamMemberService);
    }

    @Test
    @DisplayName("PUT /{memberId}/permissions should return 403 INSUFFICIENT_PERMISSIONS on escalation attempt")
    void shouldReturn403WhenPermissionsEscalationBlocked() throws Exception {
        authenticateAsProfessional();
        TeamMemberPermissionsUpdateDTO dto = new TeamMemberPermissionsUpdateDTO(Set.of(TeamPermission.BUSINESS_EDIT));
        when(teamMemberService.updateTeamMemberPermissions(
                eq(USER_ID), eq(MEMBER_ID), any(TeamMemberPermissionsUpdateDTO.class)
        )).thenThrow(new AppException(HttpStatus.FORBIDDEN, "INSUFFICIENT_PERMISSIONS", "Insufficient permissions."));

        mockMvc.perform(put("/businesses/me/team-members/{memberId}/permissions", MEMBER_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonTester.write(dto).getJson()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode", is("INSUFFICIENT_PERMISSIONS")));
    }

    @Test
    @DisplayName("PUT /{memberId}/permissions should return 401 UNAUTHORIZED without authentication")
    void shouldReturn401WhenUpdatingPermissionsUnauthenticated() throws Exception {
        TeamMemberPermissionsUpdateDTO dto = new TeamMemberPermissionsUpdateDTO(Set.of(TeamPermission.TEAM_VIEW));

        mockMvc.perform(put("/businesses/me/team-members/{memberId}/permissions", MEMBER_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonTester.write(dto).getJson()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode", is("UNAUTHORIZED")));

        verifyNoInteractions(teamMemberService);
    }

    @Test
    @DisplayName("DELETE /{memberId} should soft-delete team member and return 204 No Content")
    void shouldDeleteTeamMemberSuccessfully() throws Exception {
        authenticateAsProfessional();
        doNothing().when(teamMemberService).deleteTeamMember(USER_ID, MEMBER_ID);

        mockMvc.perform(delete("/businesses/me/team-members/{memberId}", MEMBER_ID))
                .andExpect(status().isNoContent());

        verify(teamMemberService).deleteTeamMember(USER_ID, MEMBER_ID);
    }

    @Test
    @DisplayName("Should return 401 UNAUTHORIZED when calling team member endpoints without authentication")
    void shouldReturn401WhenUnauthenticated() throws Exception {
        mockMvc.perform(get("/businesses/me/team-members/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode", is("UNAUTHORIZED")));

        verifyNoInteractions(teamMemberService);
    }

    private void authenticateAsProfessional() {
        User principal = User.builder()
                .id(USER_ID)
                .login("owner@agendaai.com")
                .role(UserRole.PROFESSIONAL)
                .emailVerified(true)
                .acceptedLgpdVersion("1.0")
                .build();
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities())
        );
    }

    private TeamMemberResponseDTO buildStaffResponse(List<TeamPermission> permissions) {
        return new TeamMemberResponseDTO(
                MEMBER_ID,
                "user-ana",
                "ana.silva@clima-frio.com",
                "Ana Silva",
                "11999990000",
                TeamRole.STAFF,
                permissions,
                null,
                null,
                null,
                true,
                CREATED_AT,
                null
        );
    }
}
