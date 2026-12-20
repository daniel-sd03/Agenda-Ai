package sodresoftwares.agendaai.model.team;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;

@Embeddable
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class TeamMemberPermissionId implements Serializable {

    private static final long serialVersionUID = 1L;

    @Column(name = "team_member_id", nullable = false)
    private String teamMemberId;

    @Enumerated(EnumType.STRING)
    @Column(name = "permission", nullable = false, length = 64)
    private TeamPermission permission;
}
