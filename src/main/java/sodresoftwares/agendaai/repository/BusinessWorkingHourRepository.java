package sodresoftwares.agendaai.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import sodresoftwares.agendaai.model.business.BusinessWorkingHour;

import java.util.List;

public interface BusinessWorkingHourRepository extends JpaRepository<BusinessWorkingHour, String> {

    List<BusinessWorkingHour> findAllByBusinessId(String businessId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM BusinessWorkingHour wh WHERE wh.business.id = :businessId")
    void deleteAllByBusinessId(@Param("businessId") String businessId);
}
