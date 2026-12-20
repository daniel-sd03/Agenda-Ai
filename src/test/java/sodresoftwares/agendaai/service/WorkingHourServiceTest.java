package sodresoftwares.agendaai.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import sodresoftwares.agendaai.dto.WorkingHourItemDTO;
import sodresoftwares.agendaai.dto.WorkingHourResponseDTO;
import sodresoftwares.agendaai.dto.WorkingHoursUpdateDTO;
import sodresoftwares.agendaai.infra.exception.AppException;
import sodresoftwares.agendaai.mapper.WorkingHourMapper;
import sodresoftwares.agendaai.model.business.Business;
import sodresoftwares.agendaai.model.business.BusinessWorkingHour;
import sodresoftwares.agendaai.model.team.TeamMember;
import sodresoftwares.agendaai.model.team.TeamPermission;
import sodresoftwares.agendaai.model.team.TeamRole;
import sodresoftwares.agendaai.repository.BusinessRepository;
import sodresoftwares.agendaai.repository.BusinessWorkingHourRepository;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("WorkingHourService Tests")
class WorkingHourServiceTest {

    private static final String USER_ID = "user-123";
    private static final String EMPLOYEE_USER_ID = "user-emp-456";
    private static final String BUSINESS_ID = "biz-123";

    @Mock
    private BusinessRepository businessRepository;

    @Mock
    private BusinessWorkingHourRepository workingHourRepository;

    @Mock
    private TeamAuthorizationService teamAuthorizationService;

    private WorkingHourService workingHourService;
    private Business business;
    private TeamMember ownerMember;

    @BeforeEach
    void setUp() {
        workingHourService = new WorkingHourService(
                businessRepository,
                workingHourRepository,
                teamAuthorizationService,
                new WorkingHourMapper()
        );
        business = Business.builder()
                .id(BUSINESS_ID)
                .name("Clima Frio")
                .slug("clima-frio")
                .isActive(true)
                .build();
        ownerMember = TeamMember.builder()
                .id("tm-owner")
                .business(business)
                .role(TeamRole.OWNER)
                .isActive(true)
                .build();
    }

    // ==================== GET WORKING HOURS ====================

    @Test
    @DisplayName("Should return working hours sorted from MONDAY to SUNDAY for any active team member")
    void shouldGetMyWorkingHoursSortedByDayOfWeek() {
        BusinessWorkingHour friday = BusinessWorkingHour.builder()
                .id("wh-fri")
                .business(business)
                .dayOfWeek(DayOfWeek.FRIDAY)
                .isActive(true)
                .startTime(LocalTime.of(8, 0))
                .endTime(LocalTime.of(17, 0))
                .build();
        BusinessWorkingHour monday = BusinessWorkingHour.builder()
                .id("wh-mon")
                .business(business)
                .dayOfWeek(DayOfWeek.MONDAY)
                .isActive(true)
                .startTime(LocalTime.of(8, 0))
                .endTime(LocalTime.of(18, 0))
                .breakStartTime(LocalTime.of(12, 0))
                .breakEndTime(LocalTime.of(13, 0))
                .build();
        BusinessWorkingHour sunday = BusinessWorkingHour.builder()
                .id("wh-sun")
                .business(business)
                .dayOfWeek(DayOfWeek.SUNDAY)
                .isActive(false)
                .build();

        TeamMember employeeMember = TeamMember.builder()
                .id("tm-emp")
                .business(business)
                .role(TeamRole.STAFF)
                .isActive(true)
                .build();

        when(teamAuthorizationService.requireActiveMembership(EMPLOYEE_USER_ID)).thenReturn(employeeMember);
        when(workingHourRepository.findAllByBusinessId(BUSINESS_ID)).thenReturn(List.of(sunday, friday, monday));

        List<WorkingHourResponseDTO> result = workingHourService.getMyWorkingHours(EMPLOYEE_USER_ID);

        assertThat(result).extracting(WorkingHourResponseDTO::dayOfWeek)
                .containsExactly(DayOfWeek.MONDAY, DayOfWeek.FRIDAY, DayOfWeek.SUNDAY);
    }

    @Test
    @DisplayName("Should throw 404 BUSINESS_NOT_FOUND when getting working hours without an active membership")
    void shouldThrowBusinessNotFoundOnGetWorkingHours() {
        when(teamAuthorizationService.requireActiveMembership(USER_ID))
                .thenThrow(new AppException(HttpStatus.NOT_FOUND, "BUSINESS_NOT_FOUND", "Business not found."));

        assertThatThrownBy(() -> workingHourService.getMyWorkingHours(USER_ID))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
                    assertThat(appEx.getErrorCode()).isEqualTo("BUSINESS_NOT_FOUND");
                });

        verifyNoInteractions(workingHourRepository);
    }

    // ==================== REPLACE WORKING HOURS ====================

    @Test
    @DisplayName("Should replace working hours using managed reference after batch delete and clear times on inactive days")
    void shouldReplaceWorkingHoursSuccessfully() {
        WorkingHoursUpdateDTO dto = new WorkingHoursUpdateDTO(List.of(
                new WorkingHourItemDTO(
                        DayOfWeek.WEDNESDAY,
                        true,
                        LocalTime.of(8, 0),
                        LocalTime.of(18, 0),
                        LocalTime.of(12, 0),
                        LocalTime.of(13, 0)
                ),
                new WorkingHourItemDTO(
                        DayOfWeek.MONDAY,
                        false,
                        LocalTime.of(9, 0),
                        LocalTime.of(17, 0),
                        null,
                        null
                )
        ));

        Business managedRef = Business.builder().id(BUSINESS_ID).build();
        when(teamAuthorizationService.requirePermission(USER_ID, TeamPermission.WORKING_HOURS_EDIT))
                .thenReturn(ownerMember);
        when(businessRepository.findByIdAndIsActiveTrueForUpdate(BUSINESS_ID)).thenReturn(Optional.of(business));
        when(businessRepository.getReferenceById(BUSINESS_ID)).thenReturn(managedRef);
        when(workingHourRepository.saveAll(anyList())).thenAnswer(invocation -> invocation.getArgument(0));

        List<WorkingHourResponseDTO> result = workingHourService.replaceMyWorkingHours(USER_ID, dto);

        var inOrder = inOrder(workingHourRepository, businessRepository);
        inOrder.verify(workingHourRepository).deleteAllByBusinessId(BUSINESS_ID);
        inOrder.verify(businessRepository).getReferenceById(BUSINESS_ID);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<BusinessWorkingHour>> captor = ArgumentCaptor.forClass(List.class);
        inOrder.verify(workingHourRepository).saveAll(captor.capture());

        List<BusinessWorkingHour> persisted = captor.getValue();
        assertThat(persisted).hasSize(2);
        assertThat(persisted).allSatisfy(wh -> assertThat(wh.getBusiness()).isSameAs(managedRef));

        assertThat(result).extracting(WorkingHourResponseDTO::dayOfWeek)
                .containsExactly(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY);

        WorkingHourResponseDTO monday = result.get(0);
        assertThat(monday.isActive()).isFalse();
        assertThat(monday.startTime()).isNull();
        assertThat(monday.endTime()).isNull();
        assertThat(monday.breakStartTime()).isNull();
        assertThat(monday.breakEndTime()).isNull();

        WorkingHourResponseDTO wednesday = result.get(1);
        assertThat(wednesday.isActive()).isTrue();
        assertThat(wednesday.startTime()).isEqualTo(LocalTime.of(8, 0));
        assertThat(wednesday.endTime()).isEqualTo(LocalTime.of(18, 0));
        assertThat(wednesday.breakStartTime()).isEqualTo(LocalTime.of(12, 0));
        assertThat(wednesday.breakEndTime()).isEqualTo(LocalTime.of(13, 0));
    }

    @Test
    @DisplayName("Should throw 403 INSUFFICIENT_PERMISSIONS when employee lacks WORKING_HOURS_EDIT")
    void shouldThrowForbiddenWhenEmployeeLacksWorkingHoursEditPermission() {
        when(teamAuthorizationService.requirePermission(EMPLOYEE_USER_ID, TeamPermission.WORKING_HOURS_EDIT))
                .thenThrow(new AppException(HttpStatus.FORBIDDEN, "INSUFFICIENT_PERMISSIONS", "Forbidden"));

        assertThatThrownBy(() -> workingHourService.replaceMyWorkingHours(
                EMPLOYEE_USER_ID, new WorkingHoursUpdateDTO(List.of())
        ))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(appEx.getErrorCode()).isEqualTo("INSUFFICIENT_PERMISSIONS");
                });

        verifyNoInteractions(businessRepository, workingHourRepository);
    }

    @Test
    @DisplayName("Should clear all working hours when empty list is submitted")
    void shouldClearWorkingHoursWhenEmptyListSubmitted() {
        when(teamAuthorizationService.requirePermission(USER_ID, TeamPermission.WORKING_HOURS_EDIT))
                .thenReturn(ownerMember);
        when(businessRepository.findByIdAndIsActiveTrueForUpdate(BUSINESS_ID)).thenReturn(Optional.of(business));

        List<WorkingHourResponseDTO> result = workingHourService.replaceMyWorkingHours(
                USER_ID, new WorkingHoursUpdateDTO(List.of())
        );

        assertThat(result).isEmpty();
        verify(workingHourRepository).deleteAllByBusinessId(BUSINESS_ID);
        verify(businessRepository, never()).getReferenceById(any());
        verify(workingHourRepository, never()).saveAll(any());
    }

    @Test
    @DisplayName("Should throw 400 DUPLICATE_WORKING_DAY when same dayOfWeek appears twice")
    void shouldThrowOnDuplicateDayOfWeek() {
        WorkingHoursUpdateDTO dto = new WorkingHoursUpdateDTO(List.of(
                new WorkingHourItemDTO(DayOfWeek.MONDAY, true, LocalTime.of(8, 0), LocalTime.of(12, 0), null, null),
                new WorkingHourItemDTO(DayOfWeek.MONDAY, true, LocalTime.of(13, 0), LocalTime.of(18, 0), null, null)
        ));

        when(teamAuthorizationService.requirePermission(USER_ID, TeamPermission.WORKING_HOURS_EDIT))
                .thenReturn(ownerMember);
        when(businessRepository.findByIdAndIsActiveTrueForUpdate(BUSINESS_ID)).thenReturn(Optional.of(business));

        assertThatThrownBy(() -> workingHourService.replaceMyWorkingHours(USER_ID, dto))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(appEx.getErrorCode()).isEqualTo("DUPLICATE_WORKING_DAY");
                });

        verifyNoInteractions(workingHourRepository);
    }

    @Test
    @DisplayName("Should throw 400 INVALID_WORKING_HOURS when startTime is not strictly before endTime")
    void shouldThrowWhenStartTimeIsAfterOrEqualToEndTime() {
        WorkingHoursUpdateDTO dto = new WorkingHoursUpdateDTO(List.of(
                new WorkingHourItemDTO(DayOfWeek.TUESDAY, true, LocalTime.of(18, 0), LocalTime.of(18, 0), null, null)
        ));

        when(teamAuthorizationService.requirePermission(USER_ID, TeamPermission.WORKING_HOURS_EDIT))
                .thenReturn(ownerMember);
        when(businessRepository.findByIdAndIsActiveTrueForUpdate(BUSINESS_ID)).thenReturn(Optional.of(business));

        assertThatThrownBy(() -> workingHourService.replaceMyWorkingHours(USER_ID, dto))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(appEx.getErrorCode()).isEqualTo("INVALID_WORKING_HOURS");
                });

        verifyNoInteractions(workingHourRepository);
    }

    @Test
    @DisplayName("Should throw 400 INVALID_WORKING_HOURS when break interval is incomplete or outside working hours")
    void shouldThrowWhenBreakIntervalIsInvalid() {
        WorkingHoursUpdateDTO incompleteBreak = new WorkingHoursUpdateDTO(List.of(
                new WorkingHourItemDTO(
                        DayOfWeek.THURSDAY, true, LocalTime.of(8, 0), LocalTime.of(18, 0),
                        LocalTime.of(12, 0), null
                )
        ));
        WorkingHoursUpdateDTO breakOutsideShift = new WorkingHoursUpdateDTO(List.of(
                new WorkingHourItemDTO(
                        DayOfWeek.THURSDAY, true, LocalTime.of(8, 0), LocalTime.of(18, 0),
                        LocalTime.of(12, 0), LocalTime.of(18, 0)
                )
        ));

        when(teamAuthorizationService.requirePermission(USER_ID, TeamPermission.WORKING_HOURS_EDIT))
                .thenReturn(ownerMember);
        when(businessRepository.findByIdAndIsActiveTrueForUpdate(BUSINESS_ID)).thenReturn(Optional.of(business));

        assertThatThrownBy(() -> workingHourService.replaceMyWorkingHours(USER_ID, incompleteBreak))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(appEx.getErrorCode()).isEqualTo("INVALID_WORKING_HOURS");
                });

        assertThatThrownBy(() -> workingHourService.replaceMyWorkingHours(USER_ID, breakOutsideShift))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> {
                    AppException appEx = (AppException) ex;
                    assertThat(appEx.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(appEx.getErrorCode()).isEqualTo("INVALID_WORKING_HOURS");
                });

        verifyNoInteractions(workingHourRepository);
    }
}
