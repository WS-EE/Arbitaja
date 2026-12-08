package com.arbitaja.backend.pam.adapter.out.persistence.entity;

import jakarta.persistence.*;
import lombok.*;

import java.sql.Timestamp;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * JPA Entity for Role persistence.
 */
@Entity
@Table(name = "role")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(of = "id")
@ToString(exclude = {"rolePermissions", "userRoles"})
public class RoleJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "name", nullable = false)
    @NonNull
    private String name;

    @Column(name = "description")
    private String description;

    @Column(name = "is_system", nullable = false)
    private boolean system;

    /** {@code global}, {@code competition} or {@code any}. */
    @Builder.Default
    @Column(name = "assignable_scope", nullable = false)
    private String assignableScope = "global";

    @Column(name = "created_at")
    private Timestamp createdAt;

    @Column(name = "changed_at")
    private Timestamp changedAt;

    @Builder.Default
    @OneToMany(mappedBy = "role", fetch = FetchType.EAGER)
    private Set<RolePermissionJpaEntity> rolePermissions = new LinkedHashSet<>();

    @Builder.Default
    @OneToMany(mappedBy = "role", fetch = FetchType.LAZY)
    private Set<UserRoleJpaEntity> userRoles = new LinkedHashSet<>();
}
