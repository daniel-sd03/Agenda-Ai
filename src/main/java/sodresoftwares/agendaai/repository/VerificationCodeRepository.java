package sodresoftwares.agendaai.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import sodresoftwares.agendaai.model.token.VerificationCode;
import sodresoftwares.agendaai.model.token.VerificationCodeType;

import java.util.Optional;

public interface VerificationCodeRepository extends JpaRepository<VerificationCode, String> {

    Optional<VerificationCode> findTopByUserIdAndTypeOrderByCreatedAtDesc(String userId, VerificationCodeType type);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<VerificationCode> findTopByUserIdAndTypeAndUsedFalseOrderByCreatedAtDesc(
            String userId,
            VerificationCodeType type
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE VerificationCode vc " +
            "SET vc.used = true " +
            "WHERE vc.user.id = :userId " +
            "AND vc.type = :type " +
            "AND vc.used = false")
    int invalidateUnusedByUserIdAndType(
            @Param("userId") String userId,
            @Param("type") VerificationCodeType type
    );
}
