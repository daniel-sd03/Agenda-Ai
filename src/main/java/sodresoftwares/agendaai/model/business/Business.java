package sodresoftwares.agendaai.model.business;

import jakarta.persistence.*;
import lombok.*;
import org.springframework.data.annotation.CreatedBy;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedBy;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;
import sodresoftwares.agendaai.model.user.User;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "businesses")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(of = "id")
@EntityListeners(AuditingEntityListener.class)
public class Business {

    public static final String DEFAULT_TIMEZONE = "America/Sao_Paulo";
    public static final int DEFAULT_VISIT_DURATION_MINUTES = 60;
    public static final int DEFAULT_RESERVATION_HOLD_MINUTES = 30;
    public static final int DEFAULT_BUFFER_MINUTES = 0;
    public static final int DEFAULT_WARRANTY_DAYS = 90;

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User owner;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(nullable = false, unique = true, length = 100)
    private String slug;

    @Column(name = "cpf_cnpj", nullable = false, length = 14)
    private String cpfCnpj;

    @Column(name = "postal_code", length = 8)
    private String postalCode;

    @Column(nullable = false, length = 100)
    private String city;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 2)
    private BrazilianState state;

    @Column(precision = 9, scale = 6)
    private BigDecimal latitude;

    @Column(precision = 9, scale = 6)
    private BigDecimal longitude;

    @Column(name = "service_radius_km")
    private Integer serviceRadiusKm;

    @Builder.Default
    @Column(nullable = false, length = 64)
    private String timezone = DEFAULT_TIMEZONE;

    @Builder.Default
    @Column(name = "visit_duration_minutes", nullable = false)
    private Integer visitDurationMinutes = DEFAULT_VISIT_DURATION_MINUTES;

    @Builder.Default
    @Column(name = "reservation_hold_minutes", nullable = false)
    private Integer reservationHoldMinutes = DEFAULT_RESERVATION_HOLD_MINUTES;

    @Builder.Default
    @Column(name = "buffer_minutes", nullable = false)
    private Integer bufferMinutes = DEFAULT_BUFFER_MINUTES;

    @Builder.Default
    @Column(name = "warranty_default_days", nullable = false)
    private Integer warrantyDefaultDays = DEFAULT_WARRANTY_DAYS;

    @Column(name = "warranty_terms", columnDefinition = "TEXT")
    private String warrantyTerms;

    @Builder.Default
    @Column(name = "is_active", nullable = false)
    private boolean isActive = true;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @LastModifiedDate
    @Column(name = "updated_at")
    private Instant updatedAt;

    @CreatedBy
    @Column(name = "created_by", updatable = false)
    private String createdBy;

    @LastModifiedBy
    @Column(name = "updated_by")
    private String updatedBy;
}
