package sodresoftwares.agendaai.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import sodresoftwares.agendaai.infra.validation.CpfOrCnpj;

import java.math.BigDecimal;

public record BusinessCreateDTO(
        @NotBlank(message = "Name is required")
        @Size(max = 150, message = "Name must be at most 150 characters")
        String name,

        @NotBlank(message = "Slug is required")
        @Size(max = 100, message = "Slug must be at most 100 characters")
        @Pattern(
                regexp = "^\\s*[A-Za-z0-9]+(?:-[A-Za-z0-9]+)*\\s*$",
                message = "Slug must contain only letters, numbers and hyphens"
        )
        String slug,

        @NotBlank(message = "CPF/CNPJ is required")
        @Size(max = 18, message = "CPF/CNPJ must be at most 18 characters")
        @CpfOrCnpj
        String cpfCnpj,

        @Size(max = 10, message = "Postal code must be at most 10 characters")
        String postalCode,

        @NotBlank(message = "City is required")
        @Size(max = 100, message = "City must be at most 100 characters")
        String city,

        @NotBlank(message = "State is required")
        @Pattern(regexp = "^\\s*[A-Za-z]{2}\\s*$", message = "State must be a 2-letter UF code")
        String state,

        @DecimalMin(value = "-90.0", message = "Latitude must be between -90 and 90")
        @DecimalMax(value = "90.0", message = "Latitude must be between -90 and 90")
        BigDecimal latitude,

        @DecimalMin(value = "-180.0", message = "Longitude must be between -180 and 180")
        @DecimalMax(value = "180.0", message = "Longitude must be between -180 and 180")
        BigDecimal longitude,

        @Min(value = 1, message = "Service radius must be at least 1 km")
        Integer serviceRadiusKm,

        @Size(max = 64, message = "Timezone must be at most 64 characters")
        String timezone,

        @Min(value = 5, message = "Visit duration must be at least 5 minutes")
        Integer visitDurationMinutes,

        @Min(value = 5, message = "Reservation hold must be at least 5 minutes")
        Integer reservationHoldMinutes,

        @Min(value = 0, message = "Buffer minutes must be at least 0")
        Integer bufferMinutes,

        @Min(value = 0, message = "Warranty default days must be at least 0")
        Integer warrantyDefaultDays,

        String warrantyTerms
) {}
