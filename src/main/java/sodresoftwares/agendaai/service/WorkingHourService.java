package sodresoftwares.agendaai.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sodresoftwares.agendaai.dto.WorkingHourItemDTO;
import sodresoftwares.agendaai.dto.WorkingHourResponseDTO;
import sodresoftwares.agendaai.dto.WorkingHoursUpdateDTO;
import sodresoftwares.agendaai.infra.exception.AppException;
import sodresoftwares.agendaai.mapper.WorkingHourMapper;
import sodresoftwares.agendaai.model.business.Business;
import sodresoftwares.agendaai.model.business.BusinessWorkingHour;
import sodresoftwares.agendaai.model.team.TeamMember;
import sodresoftwares.agendaai.model.team.TeamPermission;
import sodresoftwares.agendaai.repository.BusinessRepository;
import sodresoftwares.agendaai.repository.BusinessWorkingHourRepository;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

@Service
@Slf4j
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class WorkingHourService {

    private static final Comparator<BusinessWorkingHour> WORKING_HOUR_COMPARATOR =
            Comparator.comparingInt((BusinessWorkingHour wh) -> wh.getDayOfWeek().getValue())
                    .thenComparing(BusinessWorkingHour::getStartTime, Comparator.nullsLast(Comparator.naturalOrder()));

    private final BusinessRepository businessRepository;
    private final BusinessWorkingHourRepository workingHourRepository;
    private final TeamAuthorizationService teamAuthorizationService;
    private final WorkingHourMapper workingHourMapper;

    public List<WorkingHourResponseDTO> getMyWorkingHours(String userId) {
        TeamMember member = teamAuthorizationService.requireActiveMembership(userId);
        Business business = member.getBusiness();

        return workingHourRepository.findAllByBusinessId(business.getId()).stream()
                .sorted(WORKING_HOUR_COMPARATOR)
                .map(workingHourMapper::toResponseDTO)
                .toList();
    }

    @Transactional
    public List<WorkingHourResponseDTO> replaceMyWorkingHours(String userId, WorkingHoursUpdateDTO data) {
        TeamMember member = teamAuthorizationService.requirePermission(userId, TeamPermission.WORKING_HOURS_EDIT);
        Business business = businessRepository.findByIdAndIsActiveTrueForUpdate(member.getBusiness().getId())
                .orElseThrow(() -> {
                    log.warn("Working hours replacement failed: active business not found");
                    return new AppException(
                            HttpStatus.NOT_FOUND,
                            "BUSINESS_NOT_FOUND",
                            "Business not found."
                    );
                });

        List<WorkingHourItemDTO> items = data.workingHours();
        validateWorkingHours(items);

        String businessId = business.getId();
        workingHourRepository.deleteAllByBusinessId(businessId);

        if (items.isEmpty()) {
            log.info("Cleared working hours for businessId={}", businessId);
            return List.of();
        }

        Business managedBusinessRef = businessRepository.getReferenceById(businessId);
        List<BusinessWorkingHour> newWorkingHours = items.stream()
                .map(item -> toEntity(managedBusinessRef, item))
                .toList();

        List<BusinessWorkingHour> saved = workingHourRepository.saveAll(newWorkingHours);
        log.info("Replaced working hours for businessId={}, count={}", businessId, saved.size());

        return saved.stream()
                .sorted(WORKING_HOUR_COMPARATOR)
                .map(workingHourMapper::toResponseDTO)
                .toList();
    }

    private void validateWorkingHours(List<WorkingHourItemDTO> items) {
        Set<DayOfWeek> seenDays = EnumSet.noneOf(DayOfWeek.class);

        for (WorkingHourItemDTO item : items) {
            if (!seenDays.add(item.dayOfWeek())) {
                log.warn("Working hours validation failed: duplicate dayOfWeek={}", item.dayOfWeek());
                throw new AppException(
                        HttpStatus.BAD_REQUEST,
                        "DUPLICATE_WORKING_DAY",
                        "Duplicate working hour entry for day: " + item.dayOfWeek() + "."
                );
            }

            if (item.isActive()) {
                validateActiveDaySchedule(item);
            }
        }
    }

    private void validateActiveDaySchedule(WorkingHourItemDTO item) {
        LocalTime startTime = item.startTime();
        LocalTime endTime = item.endTime();

        if (startTime == null || endTime == null || !startTime.isBefore(endTime)) {
            log.warn("Working hours validation failed: invalid start/end time for dayOfWeek={}", item.dayOfWeek());
            throw new AppException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_WORKING_HOURS",
                    "Start time must be strictly before end time for active day: " + item.dayOfWeek() + "."
            );
        }

        LocalTime breakStart = item.breakStartTime();
        LocalTime breakEnd = item.breakEndTime();

        if ((breakStart == null) != (breakEnd == null)) {
            log.warn("Working hours validation failed: incomplete break interval for dayOfWeek={}", item.dayOfWeek());
            throw new AppException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_WORKING_HOURS",
                    "Break start and end times must both be provided or both be omitted for day: " + item.dayOfWeek() + "."
            );
        }

        if (breakStart != null) {
            if (!breakStart.isBefore(breakEnd)
                    || !startTime.isBefore(breakStart)
                    || !breakEnd.isBefore(endTime)) {
                log.warn("Working hours validation failed: invalid break interval for dayOfWeek={}", item.dayOfWeek());
                throw new AppException(
                        HttpStatus.BAD_REQUEST,
                        "INVALID_WORKING_HOURS",
                        "Break interval must fall strictly within working hours for day: " + item.dayOfWeek() + "."
                );
            }
        }
    }

    private BusinessWorkingHour toEntity(Business businessRef, WorkingHourItemDTO item) {
        if (!item.isActive()) {
            return BusinessWorkingHour.builder()
                    .business(businessRef)
                    .dayOfWeek(item.dayOfWeek())
                    .isActive(false)
                    .startTime(null)
                    .endTime(null)
                    .breakStartTime(null)
                    .breakEndTime(null)
                    .build();
        }

        return BusinessWorkingHour.builder()
                .business(businessRef)
                .dayOfWeek(item.dayOfWeek())
                .isActive(true)
                .startTime(item.startTime())
                .endTime(item.endTime())
                .breakStartTime(item.breakStartTime())
                .breakEndTime(item.breakEndTime())
                .build();
    }
}
