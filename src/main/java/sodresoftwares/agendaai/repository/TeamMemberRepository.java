package sodresoftwares.agendaai.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import sodresoftwares.agendaai.model.team.TeamMember;

import java.util.List;
import java.util.Optional;

public interface TeamMemberRepository extends JpaRepository<TeamMember, String> {

    boolean existsByUserId(String userId);

    @Query("SELECT tm FROM TeamMember tm " +
            "JOIN FETCH tm.business b " +
            "JOIN FETCH tm.user u " +
            "WHERE u.id = :userId " +
            "AND tm.isActive = true " +
            "AND b.isActive = true " +
            "AND u.isActive = true " +
            "AND u.deletedAt IS NULL")
    Optional<TeamMember> findActiveWithBusinessAndUserByUserId(@Param("userId") String userId);

    @Query("SELECT tm FROM TeamMember tm " +
            "JOIN FETCH tm.user u " +
            "WHERE tm.business.id = :businessId " +
            "AND u.deletedAt IS NULL")
    List<TeamMember> findAllWithUserByBusinessId(@Param("businessId") String businessId);

    @Query("SELECT tm FROM TeamMember tm " +
            "JOIN FETCH tm.user u " +
            "WHERE tm.id = :memberId " +
            "AND tm.business.id = :businessId " +
            "AND u.deletedAt IS NULL")
    Optional<TeamMember> findWithUserByIdAndBusinessId(
            @Param("memberId") String memberId,
            @Param("businessId") String businessId
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT tm FROM TeamMember tm " +
            "JOIN FETCH tm.user u " +
            "WHERE tm.id = :memberId " +
            "AND tm.business.id = :businessId " +
            "AND u.deletedAt IS NULL")
    Optional<TeamMember> findWithUserByIdAndBusinessIdForUpdate(
            @Param("memberId") String memberId,
            @Param("businessId") String businessId
    );
}
