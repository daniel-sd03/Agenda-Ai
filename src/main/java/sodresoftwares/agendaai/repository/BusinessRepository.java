package sodresoftwares.agendaai.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import sodresoftwares.agendaai.model.business.Business;

import java.util.Optional;

public interface BusinessRepository extends JpaRepository<Business, String> {

    boolean existsByOwnerId(String ownerId);

    boolean existsBySlug(String slug);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT b FROM Business b WHERE b.id = :businessId AND b.isActive = true")
    Optional<Business> findByIdAndIsActiveTrueForUpdate(@Param("businessId") String businessId);
}
