package sodresoftwares.agendaai.mapper;

import org.springframework.stereotype.Component;
import sodresoftwares.agendaai.dto.UserResponseDTO;
import sodresoftwares.agendaai.model.user.User;

@Component
public class UserMapper {

    public UserResponseDTO toResponseDTO(User user, boolean lgpdAccepted, String acceptedLgpdVersion) {
        return new UserResponseDTO(
                user.getId(),
                user.getLogin(),
                user.getName(),
                user.getPhone(),
                user.getRole(),
                user.isEmailVerified(),
                user.isTutorialCompleted(),
                lgpdAccepted,
                acceptedLgpdVersion,
                user.getCreatedAt()
        );
    }
}
