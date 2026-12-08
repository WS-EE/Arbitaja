package com.arbitaja.backend.pam.adapter.out.persistence.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.OffsetDateTime;

/**
 * JPA Entity for {@code role_permission} (PA: a permission granted to a role).
 */
@Entity
@Table(name = "role_permission")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(of = "id")
@ToString
public class RolePermissionJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @ManyToOne
    @JoinColumn(name = "permission_id", nullable = false)
    @NonNull
    private PermissionJpaEntity permission;

    @ManyToOne
    @JoinColumn(name = "role_id", nullable = false)
    @NonNull
    @ToString.Exclude
    private RoleJpaEntity role;

    @Column(name = "created_at", insertable = false, updatable = false)
    private OffsetDateTime createdAt;
}
