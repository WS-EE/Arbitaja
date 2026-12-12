package com.arbitaja.backend.pam.core.port.in.review;

import com.arbitaja.backend.pam.core.domain.model.Permission;
import com.arbitaja.backend.pam.core.domain.model.RoleAssignment;

import java.util.List;

/**
 * The NIST RBAC review functions: read-only views of assignments and permissions.
 */
public interface ReviewAccessUseCase {

    /**
     * AssignedUsers: the assignments of a role; with {@code inherited}, AuthorizedUsers: also the
     * assignments of every role above it (each row names the assigned role). 404 if the role doesn't exist.
     */
    List<RoleAssignment> assignedUsers(Integer roleId, boolean inherited);

    /**
     * AssignedRoles: a user's assignments; with {@code inherited}, AuthorizedRoles: also every role
     * below them, in the same scope, with {@code inheritedFrom} set. 404 if the user doesn't exist.
     */
    List<RoleAssignment> assignedRoles(Integer userId, boolean inherited);

    /**
     * RolePermissions, optionally only those on one object type (RoleOperationsOnObject); with
     * {@code inherited}, also the permissions of every role below it.
     */
    List<Permission> rolePermissions(Integer roleId, String objectType, boolean inherited);

    /** UserPermissions: the user's effective permissions in a scope ({@code null} = global). */
    List<Permission> userPermissions(Integer userId, Integer competitionId);
}
