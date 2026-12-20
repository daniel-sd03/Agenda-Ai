package sodresoftwares.agendaai.dto;

import java.time.DayOfWeek;
import java.time.LocalTime;

public record WorkingHourResponseDTO(
        String id,
        DayOfWeek dayOfWeek,
        boolean isActive,
        LocalTime startTime,
        LocalTime endTime,
        LocalTime breakStartTime,
        LocalTime breakEndTime
) {}
