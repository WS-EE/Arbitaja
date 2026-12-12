package com.arbitaja.backend.pam.adapter.out.persistence.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.Formula;

import java.time.Instant;

/**
 * JPA entity for {@code api_key}. The owner's and creator's usernames come from read-only
 * {@link UsernameRefJpaEntity} joins, the competition's name from a formula (competition is
 * another module's table, so there is no entity for it here).
 */
@Entity
@Table(name = "api_key")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(of = "id")
@ToString(exclude = {"keyHash", "owner", "createdBy"})
public class ApiKeyJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "user_id", nullable = false)
    private Integer userId;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "key_hash", nullable = false, length = 64, updatable = false)
    private String keyHash;

    @Column(name = "key_prefix", nullable = false, length = 16, updatable = false)
    private String keyPrefix;

    @Column(name = "competition_id")
    private Integer competitionId;

    /** {@code score} or {@code agent} (spec 0023). */
    @Column(name = "kind", nullable = false, updatable = false)
    private String kind;

    @Column(name = "created_by_user_id")
    private Integer createdByUserId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "last_used_at")
    private Instant lastUsedAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "user_id", insertable = false, updatable = false)
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private UsernameRefJpaEntity owner;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "created_by_user_id", insertable = false, updatable = false)
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private UsernameRefJpaEntity createdBy;

    @Formula("(SELECT c.name FROM competition c WHERE c.id = competition_id)")
    private String competitionName;

    public String getOwnerUsername() {
        return owner == null ? null : owner.getUsername();
    }

    public String getCreatedByUsername() {
        return createdBy == null ? null : createdBy.getUsername();
    }
}
