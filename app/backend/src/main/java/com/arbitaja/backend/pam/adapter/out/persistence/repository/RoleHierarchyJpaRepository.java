package com.arbitaja.backend.pam.adapter.out.persistence.repository;

import com.arbitaja.backend.pam.adapter.out.persistence.entity.RoleHierarchyJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface RoleHierarchyJpaRepository extends JpaRepository<RoleHierarchyJpaEntity, Integer> {

    // Take the same lock as role_hierarchy_no_cycle before either check, even when no pair exists yet.
    @Modifying
    @Query(value = "LOCK TABLE role_hierarchy IN SHARE ROW EXCLUSIVE MODE", nativeQuery = true)
    void lockForEdit();

    /** Rows of [id, name] for the direct juniors of a role. */
    @Query(value = """
            SELECT r.id, r.name FROM role_hierarchy rh JOIN role r ON r.id = rh.junior_role_id
            WHERE rh.senior_role_id = :roleId ORDER BY r.name
        """, nativeQuery = true)
    List<Object[]> findJuniors(@Param("roleId") Integer roleId);

    /** Rows of [id, name] for the direct seniors of a role. */
    @Query(value = """
            SELECT r.id, r.name FROM role_hierarchy rh JOIN role r ON r.id = rh.senior_role_id
            WHERE rh.junior_role_id = :roleId ORDER BY r.name
        """, nativeQuery = true)
    List<Object[]> findSeniors(@Param("roleId") Integer roleId);

    @Query(value = """
            WITH RECURSIVE below(role_id) AS (
                SELECT junior_role_id FROM role_hierarchy WHERE senior_role_id = :roleId
                UNION
                SELECT rh.junior_role_id FROM below b JOIN role_hierarchy rh ON rh.senior_role_id = b.role_id
            )
            SELECT role_id FROM below
        """, nativeQuery = true)
    List<Integer> findAllBelow(@Param("roleId") Integer roleId);

    @Query(value = """
            WITH RECURSIVE above(role_id) AS (
                SELECT senior_role_id FROM role_hierarchy WHERE junior_role_id = :roleId
                UNION
                SELECT rh.senior_role_id FROM above a JOIN role_hierarchy rh ON rh.junior_role_id = a.role_id
            )
            SELECT role_id FROM above
        """, nativeQuery = true)
    List<Integer> findAllAbove(@Param("roleId") Integer roleId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "INSERT INTO role_hierarchy (senior_role_id, junior_role_id) VALUES (:seniorId, :juniorId)",
        nativeQuery = true)
    void insertPair(@Param("seniorId") Integer seniorId, @Param("juniorId") Integer juniorId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "DELETE FROM role_hierarchy WHERE senior_role_id = :seniorId AND junior_role_id = :juniorId",
        nativeQuery = true)
    void deletePair(@Param("seniorId") Integer seniorId, @Param("juniorId") Integer juniorId);
}
