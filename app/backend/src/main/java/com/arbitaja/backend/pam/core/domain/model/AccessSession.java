package com.arbitaja.backend.pam.core.domain.model;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What the current user may do (SessionRoles and SessionPermissions, spec 0005): the effective
 * keys globally, and in every competition where they differ from the global ones (a role limited
 * to that competition, or the conflict-of-interest rule because the user competes there).
 */
public record AccessSession(
    Integer userId,
    String username,
    List<RoleAssignment> assignments,
    Set<String> permissions,
    Map<Integer, Set<String>> competitionPermissions,
    /** Roles from dynamic separation-of-duties sets that the user holds: the ones they can switch. */
    List<RoleRef> switchableRoles,
    /** The switchable roles switched on in this session. */
    Set<Integer> activeSwitchableRoleIds
) {
}
