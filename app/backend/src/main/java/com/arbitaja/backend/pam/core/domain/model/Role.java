package com.arbitaja.backend.pam.core.domain.model;

import com.arbitaja.backend.pam.core.domain.enums.RoleScope;
import lombok.*;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;

/**
 * Domain entity representing a Role in the permission system.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(of = "id")
@ToString(exclude = {"userRoles", "rolePermissions"})
public class Role {

    /**
     * The system role every new user gets. System roles can't be renamed or deleted
     * (decisions/0010.*), so the name identifies it reliably.
     */
    public static final String DEFAULT_ROLE_NAME = "user";

    private Integer id;

    @NonNull
    private String name;

    private String description;

    /** A role the system relies on: it can't be deleted or renamed. */
    private boolean system;

    @Builder.Default
    private RoleScope assignableScope = RoleScope.GLOBAL;

    private Timestamp createdAt;

    private Timestamp changedAt;

    @Builder.Default
    private Set<RolePermission> rolePermissions = new HashSet<>();

    @Builder.Default
    private Set<UserRole> userRoles = new HashSet<>();

    /**
     * Factory method to create new Role
     */
    public static Role createNew(@NonNull String name, @NonNull Instant at) {
        Timestamp now = Timestamp.from(at);
        return Role.builder()
            .name(name)
            .createdAt(now)
            .changedAt(now)
            .build();
    }
}
