package com.arbitaja.backend.pam.core.domain.model;

import java.util.List;

/**
 * A role's place in the role hierarchy (RH): the roles it inherits directly (juniors) and the
 * roles that inherit it directly (seniors).
 */
public record RoleHierarchy(Integer roleId, String roleName, List<RoleRef> juniors, List<RoleRef> seniors) {
}
