package com.arbitaja.backend.pam.adapter.out.persistence;

import com.arbitaja.backend.pam.adapter.out.persistence.mapper.PersistenceMapper;
import com.arbitaja.backend.pam.adapter.out.persistence.repository.RolePermissionJpaRepository;
import com.arbitaja.backend.pam.core.domain.model.RolePermission;
import com.arbitaja.backend.pam.core.port.out.role.RolePermissionRepositoryPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/**
 * Persistence adapter implementing RolePermissionRepositoryPort.
 */
@Component
@RequiredArgsConstructor
public class RolePermissionPersistenceAdapter implements RolePermissionRepositoryPort {

    private final RolePermissionJpaRepository rolePermissionJpaRepository;
    private final PersistenceMapper mapper;
    private final EffectivePermissionsRequestCache requestCache;

    @Override
    public Optional<RolePermission> findById(@NonNull Integer id) {
        return rolePermissionJpaRepository.findById(id)
            .map(mapper::toDomain);
    }

    @Override
    public List<RolePermission> findAll() {
        return rolePermissionJpaRepository.findAll().stream()
            .map(mapper::toDomain)
            .toList();
    }

    @Override
    public List<RolePermission> findByRoleId(@NonNull Integer roleId) {
        return rolePermissionJpaRepository.findByRoleId(roleId).stream()
            .map(mapper::toDomain)
            .toList();
    }

    @Override
    public RolePermission save(@NonNull RolePermission rolePermission) {
        requestCache.clear();
        var entity = mapper.toEntity(rolePermission);
        var savedEntity = rolePermissionJpaRepository.save(entity);
        return mapper.toDomain(savedEntity);
    }

    @Override
    public void delete(@NonNull RolePermission rolePermission) {
        requestCache.clear();
        if (rolePermission.getId() != null) {
            rolePermissionJpaRepository.deleteById(rolePermission.getId());
            return;
        }
        rolePermissionJpaRepository.delete(mapper.toEntity(rolePermission));
    }

    @Override
    public void deleteById(@NonNull Integer id) {
        requestCache.clear();
        rolePermissionJpaRepository.deleteById(id);
    }

    @Override
    public void deleteByIds(@NonNull List<Integer> ids) {
        if (!ids.isEmpty()) {
            requestCache.clear();
            rolePermissionJpaRepository.deleteByIdIn(ids);
        }
    }
}

