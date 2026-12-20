package sodresoftwares.agendaai.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record TeamMemberUpdateDTO(
        @Size(max = 150, message = "Name must be at most 150 characters")
        @Pattern(regexp = ".*\\S.*", message = "Name must not be blank")
        String name,

        @Size(max = 20, message = "Phone must be at most 20 characters")
        String phone,

        Boolean isActive,

        @Size(min = 8, max = 72, message = "New password must be between 8 and 72 characters")
        String newPassword,

        @Size(min = 8, max = 72, message = "Password confirmation must be between 8 and 72 characters")
        String confirmPassword,

        @Size(max = 10, message = "Base postal code must be at most 10 characters")
        String basePostalCode,

        @DecimalMin(value = "-90.0", message = "Base latitude must be between -90 and 90")
        @DecimalMax(value = "90.0", message = "Base latitude must be between -90 and 90")
        BigDecimal baseLatitude,

        @DecimalMin(value = "-180.0", message = "Base longitude must be between -180 and 180")
        @DecimalMax(value = "180.0", message = "Base longitude must be between -180 and 180")
        BigDecimal baseLongitude
) {}
