package com.arbitaja.backend.pam.adapter.out.persistence.entity;

import jakarta.persistence.*;
import lombok.*;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * JPA Entity for Permission persistence.
 */
@Entity
@Table(name = "permission")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(of = "id")
@ToString(exclude = "rolePermissions")
public class PermissionJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @Column(name = "name", nullable = false)
    @NonNull
    private String name;

    @Column(name = "key", nullable = false)
    @NonNull
    private String key;

    @Column(name = "operation", nullable = false)
    private String operation;

    @Column(name = "object_type", nullable = false)
    private String objectType;

    @Column(name = "scopable", nullable = false)
    private boolean scopable;

    @Column(name = "description")
    private String description;

    @Builder.Default
    @OneToMany(mappedBy = "permission", fetch = FetchType.LAZY)
    private Set<RolePermissionJpaEntity> rolePermissions = new LinkedHashSet<>();
}
