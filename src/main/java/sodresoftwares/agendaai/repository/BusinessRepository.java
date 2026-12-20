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

    Optional<Business> findByOwnerIdAndIsActiveTrue(String ownerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT b FROM Business b WHERE b.owner.id = :ownerId AND b.isActive = true")
    Optional<Business> findByOwnerIdAndIsActiveTrueForUpdate(@Param("ownerId") String ownerId);

    boolean existsBySlug(String slug);

    boolean existsBySlugAndIdNot(String slug, String id);
}
