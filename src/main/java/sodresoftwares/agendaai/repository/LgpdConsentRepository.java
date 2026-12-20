package sodresoftwares.agendaai.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import sodresoftwares.agendaai.model.user.LgpdConsent;

import java.util.Optional;

public interface LgpdConsentRepository extends JpaRepository<LgpdConsent, String> {
    boolean existsByUserIdAndTermVersion(String userId, String termVersion);
    Optional<LgpdConsent> findTopByUserIdOrderByCreatedAtDesc(String userId);
}
