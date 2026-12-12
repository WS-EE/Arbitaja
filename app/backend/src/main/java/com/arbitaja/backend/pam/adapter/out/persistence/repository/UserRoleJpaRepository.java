package com.arbitaja.backend.pam.adapter.out.persistence.repository;

import com.arbitaja.backend.pam.adapter.out.persistence.entity.UserRoleJpaEntity;
import com.arbitaja.backend.pam.adapter.out.persistence.projection.RoleAssignmentRow;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface UserRoleJpaRepository extends JpaRepository<UserRoleJpaEntity, Integer> {

    String ASSIGNMENT_ROWS = """
        SELECT new com.arbitaja.backend.pam.adapter.out.persistence.projection.RoleAssignmentRow(
            ur.id, u.id, u.username, r.id, r.name, g.id, g.username, ur.createdAt, ur.competitionId)
        FROM UserRoleJpaEntity ur
        JOIN ur.user u
        JOIN ur.role r
        LEFT JOIN UserJpaEntity g ON g.id = ur.grantedByUserId
        """;

    @Query(ASSIGNMENT_ROWS + " WHERE u.id = :userId ORDER BY r.name, ur.competitionId NULLS FIRST")
    List<RoleAssignmentRow> findAssignmentsOfUser(@Param("userId") Integer userId);

    @Query(ASSIGNMENT_ROWS + " WHERE r.id = :roleId ORDER BY u.username")
    List<RoleAssignmentRow> findAssignmentsOfRole(@Param("roleId") Integer roleId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
        INSERT INTO user_role (user_id, role_id, competition_id, granted_by_user_id, created_at)
        VALUES (:userId, :roleId, :competitionId, :grantedBy, now())
        """, nativeQuery = true)
    void insertAssignment(@Param("userId") Integer userId, @Param("roleId") Integer roleId,
                          @Param("competitionId") Integer competitionId, @Param("grantedBy") Integer grantedBy);

    @Query("SELECT COUNT(ur) > 0 FROM UserRoleJpaEntity ur WHERE ur.role.id = :roleId AND ur.competitionId IS NULL")
    boolean existsGlobalAssignmentOfRole(@Param("roleId") Integer roleId);

    @Query("SELECT COUNT(ur) > 0 FROM UserRoleJpaEntity ur WHERE ur.role.id = :roleId AND ur.competitionId IS NOT NULL")
    boolean existsCompetitionAssignmentOfRole(@Param("roleId") Integer roleId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM UserRoleJpaEntity ur WHERE ur.id = :id")
    void deleteAssignment(@Param("id") Integer id);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM UserRoleJpaEntity ur WHERE ur.user.id = :userId")
    void deleteAssignmentsOfUser(@Param("userId") Integer userId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE UserRoleJpaEntity ur SET ur.grantedByUserId = NULL WHERE ur.grantedByUserId = :userId")
    void clearGrantor(@Param("userId") Integer userId);
}
