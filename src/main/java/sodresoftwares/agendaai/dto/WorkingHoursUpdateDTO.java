package sodresoftwares.agendaai.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record WorkingHoursUpdateDTO(
        @NotNull(message = "Working hours list is required")
        @Size(max = 7, message = "At most 7 days can be provided")
        List<@NotNull(message = "Working hour item must not be null") @Valid WorkingHourItemDTO> workingHours
) {}
