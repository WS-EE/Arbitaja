package com.arbitaja.backend.pam.core.domain.model;

import java.time.Instant;

/**
 * A row of {@code user_role} (UA) as the review functions show it: who has which role, and
 * who granted it. {@code grantedByUserId} is null for assignments made before spec 0005
 * phase 2, by the system (the default role), or by a user who was deleted since.
 */
public record RoleAssignment(
    Integer id,
    Integer userId,
    String username,
    Integer roleId,
    String roleName,
    Integer grantedByUserId,
    String grantedByUsername,
    Instant createdAt,
    /** The competition the assignment is limited to; null for a global assignment. */
    Integer competitionId,
    String competitionName,
    /**
     * For an authorized (not assigned) role: the name of the assigned role it is inherited
     * through; null for the assignment itself.
     */
    String inheritedFrom
) {

    public RoleAssignment(Integer id, Integer userId, String username, Integer roleId, String roleName,
                          Integer grantedByUserId, String grantedByUsername, Instant createdAt,
                          Integer competitionId, String competitionName) {
        this(id, userId, username, roleId, roleName, grantedByUserId, grantedByUsername, createdAt,
            competitionId, competitionName, null);
    }

    /** This assignment seen as the authorized role {@code role}, inherited through it. */
    public RoleAssignment inheritedAs(RoleRef role) {
        return new RoleAssignment(id, userId, username, role.id(), role.name(), grantedByUserId, grantedByUsername,
            createdAt, competitionId, competitionName, roleName);
    }

    public boolean isGlobal() {
        return competitionId == null;
    }
}
