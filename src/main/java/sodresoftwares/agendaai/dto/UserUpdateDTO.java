package sodresoftwares.agendaai.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record UserUpdateDTO(
        @Size(max = 150, message = "Name must be at most 150 characters")
        @Pattern(regexp = ".*\\S.*", message = "Name must not be blank")
        String name,

        @Size(max = 20, message = "Phone must be at most 20 characters")
        String phone,

        Boolean tutorialCompleted
) {}
