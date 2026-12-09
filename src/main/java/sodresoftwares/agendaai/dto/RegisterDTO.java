package sodresoftwares.agendaai.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RegisterDTO(
        @NotBlank(message = "Login is required")
        @Email(message = "Login must be a valid email address")
        @Size(max = 255, message = "Login must be at most 255 characters")
        String login,

        @NotBlank(message = "Password is required")
        @Size(min = 8, max = 72, message = "Password must be between 8 and 72 characters")
        String password
) {}
