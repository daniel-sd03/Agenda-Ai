package sodresoftwares.agendaai.mapper;

import org.springframework.stereotype.Component;
import sodresoftwares.agendaai.dto.WorkingHourResponseDTO;
import sodresoftwares.agendaai.model.business.BusinessWorkingHour;

@Component
public class WorkingHourMapper {

    public WorkingHourResponseDTO toResponseDTO(BusinessWorkingHour workingHour) {
        return new WorkingHourResponseDTO(
                workingHour.getId(),
                workingHour.getDayOfWeek(),
                workingHour.isActive(),
                workingHour.getStartTime(),
                workingHour.getEndTime(),
                workingHour.getBreakStartTime(),
                workingHour.getBreakEndTime()
        );
    }
}
