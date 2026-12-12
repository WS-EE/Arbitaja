package com.arbitaja.backend.pam.adapter.out.persistence.entity;

import jakarta.persistence.*;
import lombok.*;

/**
 * JPA entity for {@code role_hierarchy}: the senior role inherits the junior role.
 */
@Entity
@Table(name = "role_hierarchy")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(of = "id")
@ToString
public class RoleHierarchyJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @ManyToOne
    @JoinColumn(name = "senior_role_id", nullable = false)
    @NonNull
    private RoleJpaEntity seniorRole;

    @ManyToOne
    @JoinColumn(name = "junior_role_id", nullable = false)
    @NonNull
    private RoleJpaEntity juniorRole;
}
