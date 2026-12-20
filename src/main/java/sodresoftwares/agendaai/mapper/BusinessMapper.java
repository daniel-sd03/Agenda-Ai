package sodresoftwares.agendaai.mapper;

import org.springframework.stereotype.Component;
import sodresoftwares.agendaai.dto.BusinessResponseDTO;
import sodresoftwares.agendaai.model.business.Business;

@Component
public class BusinessMapper {

    public BusinessResponseDTO toResponseDTO(Business business) {
        return new BusinessResponseDTO(
                business.getId(),
                business.getName(),
                business.getSlug(),
                business.getCpfCnpj(),
                business.getPostalCode(),
                business.getCity(),
                business.getState(),
                business.getLatitude(),
                business.getLongitude(),
                business.getServiceRadiusKm(),
                business.getTimezone(),
                business.getVisitDurationMinutes(),
                business.getReservationHoldMinutes(),
                business.getBufferMinutes(),
                business.getWarrantyDefaultDays(),
                business.getWarrantyTerms(),
                business.isActive(),
                business.getCreatedAt(),
                business.getUpdatedAt()
        );
    }
}
