package com.arbitaja.backend.pam.adapter.out.persistence.entity;

import jakarta.persistence.*;
import lombok.*;

import java.sql.Timestamp;

/**
 * JPA Entity for UserRole persistence.
 */
@Entity
@Table(name = "user_role")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(of = "id")
@ToString(exclude = {"user"})
public class UserRoleJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @ManyToOne
    @JoinColumn(name = "user_id", nullable = false)
    @NonNull
    private UserJpaEntity user;

    @ManyToOne
    @JoinColumn(name = "role_id", nullable = false)
    @NonNull
    private RoleJpaEntity role;

    @Column(name = "created_at")
    private Timestamp createdAt;

    /** Who granted the assignment; null for the default role, old rows and deleted grantors. */
    @Column(name = "granted_by_user_id")
    private Integer grantedByUserId;

    /**
     * The competition the assignment is limited to; null for global. Read-only here: assignments
     * are written with UserRoleJpaRepository.insertAssignment, so saving a user never changes it.
     */
    @Column(name = "competition_id", insertable = false, updatable = false)
    private Integer competitionId;
}

