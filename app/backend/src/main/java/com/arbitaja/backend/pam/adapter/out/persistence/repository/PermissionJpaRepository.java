package com.arbitaja.backend.pam.adapter.out.persistence.repository;

import com.arbitaja.backend.pam.adapter.out.persistence.entity.PermissionJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

/**
 * Spring Data JPA repository for PermissionJpaEntity.
 */
@Repository
public interface PermissionJpaRepository extends JpaRepository<PermissionJpaEntity, Integer> {

    /**
     * CheckAccess: the keys of the user's authorized roles in a scope. The assignments that apply
     * (global ones everywhere, competition ones only in their competition) are followed down
     * role_hierarchy to every junior, in the scope of the assignment; a competition assignment
     * then gives only scopable keys, its juniors' included. With competitionId null, only global
     * assignments count. UNION (not UNION ALL) also stops the walk on a cycle.
     */
    @Query(value = """
            WITH RECURSIVE authorized(role_id, competition_id) AS (
                SELECT ur.role_id, ur.competition_id
                FROM user_role ur
                WHERE ur.user_id = :userId
                  AND (ur.competition_id IS NULL OR ur.competition_id = CAST(:competitionId AS integer))
                UNION
                SELECT rh.junior_role_id, a.competition_id
                FROM authorized a
                JOIN role_hierarchy rh ON rh.senior_role_id = a.role_id
            )
            SELECT DISTINCT p.key
            FROM authorized a
            JOIN role_permission rp ON rp.role_id = a.role_id
            JOIN permission p ON p.id = rp.permission_id
            WHERE a.competition_id IS NULL OR p.scopable
        """, nativeQuery = true)
    List<String> findEffectivePermissionKeys(@Param("userId") Integer userId,
                                             @Param("competitionId") Integer competitionId);

    /**
     * The global keys of several users at once, as rows of (user id, key): findEffectivePermissionKeys
     * with no competition, for the user lists' profile responses.
     */
    @Query(value = """
            WITH RECURSIVE authorized(user_id, role_id) AS (
                SELECT ur.user_id, ur.role_id
                FROM user_role ur
                WHERE ur.user_id IN (:userIds)
                  AND ur.competition_id IS NULL
                UNION
                SELECT a.user_id, rh.junior_role_id
                FROM authorized a
                JOIN role_hierarchy rh ON rh.senior_role_id = a.role_id
            )
            SELECT DISTINCT a.user_id, p.key
            FROM authorized a
            JOIN role_permission rp ON rp.role_id = a.role_id
            JOIN permission p ON p.id = rp.permission_id
        """, nativeQuery = true)
    List<Object[]> findGlobalPermissionKeysOfUsers(@Param("userIds") java.util.Collection<Integer> userIds);

    /** The same as findEffectivePermissionKeys, starting only from the assignments of the session's active roles. */
    @Query(value = """
            WITH RECURSIVE authorized(role_id, competition_id) AS (
                SELECT ur.role_id, ur.competition_id
                FROM user_role ur
                WHERE ur.user_id = :userId
                  AND ur.role_id IN (:activeRoleIds)
                  AND (ur.competition_id IS NULL OR ur.competition_id = CAST(:competitionId AS integer))
                UNION
                SELECT rh.junior_role_id, a.competition_id
                FROM authorized a
                JOIN role_hierarchy rh ON rh.senior_role_id = a.role_id
                WHERE rh.junior_role_id <> ALL(CAST(:blockedJuniors AS integer[]))
            )
            SELECT DISTINCT p.key
            FROM authorized a
            JOIN role_permission rp ON rp.role_id = a.role_id
            JOIN permission p ON p.id = rp.permission_id
            WHERE a.competition_id IS NULL OR p.scopable
        """, nativeQuery = true)
    List<String> findActivePermissionKeys(@Param("userId") Integer userId,
                                          @Param("competitionId") Integer competitionId,
                                          @Param("activeRoleIds") java.util.Collection<Integer> activeRoleIds,
                                          @Param("blockedJuniors") String blockedJuniors);

    /**
     * The keys a competition-scoped assignment of the role gives: the scopable keys of the role
     * and of every role below it.
     */
    @Query(value = """
            WITH RECURSIVE below(role_id) AS (
                SELECT CAST(:roleId AS integer)
                UNION
                SELECT rh.junior_role_id FROM below b JOIN role_hierarchy rh ON rh.senior_role_id = b.role_id
            )
            SELECT DISTINCT p.key
            FROM below b
            JOIN role_permission rp ON rp.role_id = b.role_id
            JOIN permission p ON p.id = rp.permission_id
            WHERE p.scopable
        """, nativeQuery = true)
    List<String> findScopableKeysOfRole(@Param("roleId") Integer roleId);

    /** Every key the role gives through itself and every role below it (a global assignment). */
    @Query(value = """
            WITH RECURSIVE below(role_id) AS (
                SELECT CAST(:roleId AS integer)
                UNION
                SELECT rh.junior_role_id FROM below b JOIN role_hierarchy rh ON rh.senior_role_id = b.role_id
            )
            SELECT DISTINCT p.key
            FROM below b
            JOIN role_permission rp ON rp.role_id = b.role_id
            JOIN permission p ON p.id = rp.permission_id
        """, nativeQuery = true)
    List<String> findEffectiveKeysOfRole(@Param("roleId") Integer roleId);

    /** The keys of a role's permissions that are not scopable (only a global assignment gives them). */
    @Query(value = """
            SELECT DISTINCT p.key
            FROM role_permission rp
            JOIN permission p ON p.id = rp.permission_id
            WHERE rp.role_id = :roleId AND NOT p.scopable
        """, nativeQuery = true)
    List<String> findNonScopableKeysOfRole(@Param("roleId") Integer roleId);

    /** The keys granted to the role itself (role_permission), without its juniors'. */
    @Query(value = """
            SELECT DISTINCT p.key
            FROM role_permission rp
            JOIN permission p ON p.id = rp.permission_id
            WHERE rp.role_id = :roleId
        """, nativeQuery = true)
    List<String> findKeysOfRole(@Param("roleId") Integer roleId);

    /**
     * Lock-out rule: users who can log in and whose global roles, with their juniors, give them
     * every one of the keys (the lock-out keys aren't scopable, so competition-scoped assignments
     * can't give them).
     */
    @Query(value = """
            WITH RECURSIVE authorized(user_id, role_id) AS (
                SELECT ur.user_id, ur.role_id
                FROM user_role ur
                JOIN "user" u ON u.id = ur.user_id AND u.login_enabled
                WHERE ur.competition_id IS NULL
                UNION
                SELECT a.user_id, rh.junior_role_id
                FROM authorized a
                JOIN role_hierarchy rh ON rh.senior_role_id = a.role_id
            )
            SELECT COUNT(*) FROM (
                SELECT a.user_id
                FROM authorized a
                JOIN role_permission rp ON rp.role_id = a.role_id
                JOIN permission p ON p.id = rp.permission_id
                WHERE p.key IN (:keys)
                GROUP BY a.user_id
                HAVING COUNT(DISTINCT p.key) = :keyCount
            ) holders
        """, nativeQuery = true)
    long countUsersHoldingAll(@Param("keys") Collection<String> keys, @Param("keyCount") int keyCount);
}
