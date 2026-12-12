package com.arbitaja.backend.pam.adapter.out.persistence.repository;

import com.arbitaja.backend.pam.adapter.out.persistence.entity.RoleJpaEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface RoleJpaRepository extends JpaRepository<RoleJpaEntity, Integer> {
    Optional<RoleJpaEntity> findByName(String name);

    Optional<RoleJpaEntity> findByNameAndSystemTrue(String name);

    @Query("SELECT r FROM RoleJpaEntity r JOIN r.userRoles ur WHERE ur.user.id = :userId")
    List<RoleJpaEntity> findByUserId(Integer userId);

    Page<RoleJpaEntity> findByNameContainingIgnoreCase(String search, Pageable pageable);

    @Query("SELECT COUNT(ur) FROM UserRoleJpaEntity ur WHERE ur.role.id = :roleId")
    long countUsersWithRole(@Param("roleId") Integer roleId);

    @Modifying
    @Query("DELETE FROM UserRoleJpaEntity ur WHERE ur.role.id = :roleId")
    void deleteUserRoles(@Param("roleId") Integer roleId);

    @Modifying
    @Query("DELETE FROM RolePermissionJpaEntity rp WHERE rp.role.id = :roleId")
    void deleteRolePermissions(@Param("roleId") Integer roleId);

    @Modifying
    @Query("DELETE FROM RoleHierarchyJpaEntity rh WHERE rh.seniorRole.id = :roleId OR rh.juniorRole.id = :roleId")
    void deleteRoleHierarchy(@Param("roleId") Integer roleId);

    @Modifying(clearAutomatically = true)
    @Query("DELETE FROM RoleJpaEntity r WHERE r.id = :roleId")
    void deleteRole(@Param("roleId") Integer roleId);
}

