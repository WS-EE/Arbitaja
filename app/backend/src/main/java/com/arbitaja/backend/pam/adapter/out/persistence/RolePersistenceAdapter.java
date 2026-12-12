package com.arbitaja.backend.pam.adapter.out.persistence;

import com.arbitaja.backend.pam.adapter.out.persistence.entity.RoleJpaEntity;
import com.arbitaja.backend.pam.adapter.out.persistence.mapper.PersistenceMapper;
import com.arbitaja.backend.pam.adapter.out.persistence.repository.RoleJpaRepository;
import com.arbitaja.backend.pam.core.domain.model.Role;
import com.arbitaja.backend.pam.core.port.out.role.RoleRepositoryPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Persistence adapter implementing RoleRepositoryPort.
 */
@Component
@RequiredArgsConstructor
public class RolePersistenceAdapter implements RoleRepositoryPort {

    private final RoleJpaRepository roleJpaRepository;
    private final PersistenceMapper mapper;

    @Override
    public Optional<Role> findById(@NonNull Integer id) {
        return roleJpaRepository.findById(id)
            .map(mapper::toDomain);
    }

    @Override
    public Optional<Role> findByName(@NonNull String name) {
        return roleJpaRepository.findByName(name)
            .map(mapper::toDomain);
    }

    @Override
    public Optional<Role> findDefaultRole() {
        return roleJpaRepository.findByNameAndSystemTrue(Role.DEFAULT_ROLE_NAME)
            .map(mapper::toDomain);
    }

    @Override
    public List<Role> findAll() {
        return roleJpaRepository.findAll().stream()
            .map(mapper::toDomain)
            .collect(Collectors.toList());
    }

    @Override
    public List<Role> findByUserId(@NonNull Integer userId) {
        return roleJpaRepository.findByUserId(userId).stream()
            .map(mapper::toDomain)
            .collect(Collectors.toList());
    }

    @Override
    public Role save(@NonNull Role role) {
        RoleJpaEntity entity = mapper.toEntity(role);
        RoleJpaEntity savedEntity = roleJpaRepository.save(entity);
        return mapper.toDomain(savedEntity);
    }

    @Override
    public void delete(@NonNull Role role) {
        // Bulk deletes: removing the loaded entity through its cascades fails with a TransientObjectException.
        Integer id = role.getId();
        roleJpaRepository.deleteUserRoles(id);
        roleJpaRepository.deleteRolePermissions(id);
        roleJpaRepository.deleteRoleHierarchy(id);
        roleJpaRepository.deleteRole(id);
    }

    @Override
    public long countUsersWithRole(@NonNull Integer roleId) {
        return roleJpaRepository.countUsersWithRole(roleId);
    }

    @Override
    public Page<Role> findPaged(String search, Pageable pageable) {
        String s = search == null ? "" : search;
        return roleJpaRepository.findByNameContainingIgnoreCase(s, pageable)
            .map(mapper::toDomain);
    }
}

