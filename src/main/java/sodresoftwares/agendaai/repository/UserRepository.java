package sodresoftwares.agendaai.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import sodresoftwares.agendaai.model.user.User;

import java.util.Optional;

public interface UserRepository extends JpaRepository<User, String> {
    Optional<User> findByLogin(String login);
    Optional<User> findByLoginAndIsActiveTrueAndDeletedAtIsNull(String login);
    boolean existsByLogin(String login);
    Optional<User> findByGoogleId(String googleId);
    Optional<User> findByIdAndIsActiveTrueAndDeletedAtIsNull(String id);
}
