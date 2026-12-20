package sodresoftwares.agendaai.dto;

import jakarta.validation.constraints.NotNull;

import java.time.DayOfWeek;
import java.time.LocalTime;

public record WorkingHourItemDTO(
        @NotNull(message = "Day of week is required")
        DayOfWeek dayOfWeek,

        boolean isActive,

        LocalTime startTime,

        LocalTime endTime,

        LocalTime breakStartTime,

        LocalTime breakEndTime
) {}
