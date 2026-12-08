package com.arbitaja.backend.pam.core.port.in.role;

import com.arbitaja.backend.pam.core.domain.model.RoleHierarchy;

import java.util.List;

/** AddInheritance and DeleteInheritance (NIST hierarchical RBAC), plus reading a role's place in the hierarchy. */
public interface ManageRoleHierarchyUseCase {

    /** The role's direct juniors and seniors. 404 if the role doesn't exist. */
    RoleHierarchy hierarchy(Integer roleId);

    /**
     * Sets the roles the role inherits directly: adds the missing pairs and removes the others,
     * under the hierarchy, escalation and lock-out rules.
     */
    RoleHierarchy setJuniors(Integer roleId, List<Integer> juniorRoleIds);
}
