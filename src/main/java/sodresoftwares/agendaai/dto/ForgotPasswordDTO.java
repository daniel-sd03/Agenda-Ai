package sodresoftwares.agendaai.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ForgotPasswordDTO(
        @NotBlank(message = "Login is required")
        @Email(message = "Login must be a valid email address")
        @Size(max = 255, message = "Login must be at most 255 characters")
        String login
) {}
