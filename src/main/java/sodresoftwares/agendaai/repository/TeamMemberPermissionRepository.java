package sodresoftwares.agendaai.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import sodresoftwares.agendaai.model.team.TeamMemberPermission;
import sodresoftwares.agendaai.model.team.TeamMemberPermissionId;
import sodresoftwares.agendaai.model.team.TeamPermission;

import java.util.Collection;
import java.util.List;

public interface TeamMemberPermissionRepository
        extends JpaRepository<TeamMemberPermission, TeamMemberPermissionId> {

    boolean existsByIdTeamMemberIdAndIdPermission(String teamMemberId, TeamPermission permission);

    List<TeamMemberPermission> findAllByIdTeamMemberId(String teamMemberId);

    List<TeamMemberPermission> findAllByIdTeamMemberIdIn(Collection<String> teamMemberIds);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM TeamMemberPermission tmp WHERE tmp.id.teamMemberId = :teamMemberId")
    void deleteAllByTeamMemberId(@Param("teamMemberId") String teamMemberId);
}
