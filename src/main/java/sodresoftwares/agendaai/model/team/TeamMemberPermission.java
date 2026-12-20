package sodresoftwares.agendaai.model.team;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "team_member_permissions")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(of = "id")
public class TeamMemberPermission {

    @EmbeddedId
    private TeamMemberPermissionId id;

    @MapsId("teamMemberId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "team_member_id", nullable = false)
    private TeamMember teamMember;
}
