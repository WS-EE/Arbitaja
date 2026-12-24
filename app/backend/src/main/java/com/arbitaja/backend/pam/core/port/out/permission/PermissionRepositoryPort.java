package com.arbitaja.backend.pam.core.port.out.permission;

import com.arbitaja.backend.pam.core.domain.model.Permission;
import lombok.NonNull;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Output port for reading permissions. Permissions are inserted by Liquibase only.
 */
public interface PermissionRepositoryPort {

    /**
     * Find permission by ID
     *
     * @param id Permission ID
     * @return Optional containing permission if found
     */
    Optional<Permission> findById(@NonNull Integer id);

    /**
     * Find all permissions
     *
     * @return List of all permissions
     */
    List<Permission> findAll();

    /**
     * The permission keys a user holds in a scope, through their role assignments and every role
     * below them in the hierarchy.
     *
     * @param userId        user ID
     * @param competitionId the competition, or {@code null} for the global scope
     */
    Set<String> findEffectivePermissionKeys(@NonNull Integer userId, Integer competitionId);

    /** findEffectivePermissionKeys in the global scope for several users at once; users without keys are left out. */
    java.util.Map<Integer, Set<String>> findGlobalPermissionKeysOfUsers(@NonNull java.util.Collection<Integer> userIds);

    /** Start from active assignments and stop at any junior blocked by a dynamic set. */
    Set<String> findActivePermissionKeys(@NonNull Integer userId, Integer competitionId,
                                         @NonNull Set<Integer> activeRoleIds, @NonNull Set<Integer> blockedJuniors);

    /** The permission keys granted to the role itself, without its juniors'. */
    Set<String> findKeysOfRole(@NonNull Integer roleId);

    /** Every key a global assignment of the role gives: its own and its juniors', recursively. */
    Set<String> findEffectiveKeysOfRole(@NonNull Integer roleId);

    /** The keys a competition-scoped assignment of the role gives: the scopable ones of the role and its juniors. */
    Set<String> findScopableKeysOfRole(@NonNull Integer roleId);

    /** The role's keys that only a global assignment gives. */
    Set<String> findNonScopableKeysOfRole(@NonNull Integer roleId);

    /**
     * How many users hold every one of the keys in the global scope. Used by the lock-out
     * rule after a change, so it reads the current state of the transaction, never the
     * request cache.
     */
    long countUsersHoldingAll(@NonNull Set<String> keys);
}
