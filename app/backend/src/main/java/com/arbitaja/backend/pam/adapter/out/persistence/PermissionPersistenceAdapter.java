package com.arbitaja.backend.pam.adapter.out.persistence;

import com.arbitaja.backend.common.persistence.NativeValues;

import com.arbitaja.backend.pam.adapter.out.persistence.mapper.PersistenceMapper;
import com.arbitaja.backend.pam.adapter.out.persistence.repository.PermissionJpaRepository;
import com.arbitaja.backend.pam.core.domain.model.Permission;
import com.arbitaja.backend.pam.core.port.out.permission.PermissionRepositoryPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Persistence adapter implementing PermissionRepositoryPort.
 */
@Component
@RequiredArgsConstructor
public class PermissionPersistenceAdapter implements PermissionRepositoryPort {

    private final PermissionJpaRepository permissionJpaRepository;
    private final PersistenceMapper mapper;
    private final EffectivePermissionsRequestCache requestCache;

    @Override
    public Optional<Permission> findById(@NonNull Integer id) {
        return permissionJpaRepository.findById(id)
            .map(mapper::toDomain);
    }

    @Override
    public List<Permission> findAll() {
        return permissionJpaRepository.findAll().stream()
            .map(mapper::toDomain)
            .collect(Collectors.toList());
    }


    @Override
    public Set<String> findEffectivePermissionKeys(@NonNull Integer userId, Integer competitionId) {
        return requestCache.get(userId, competitionId,
            () -> new HashSet<>(permissionJpaRepository.findEffectivePermissionKeys(userId, competitionId)));
    }

    @Override
    public java.util.Map<Integer, Set<String>> findGlobalPermissionKeysOfUsers(@NonNull java.util.Collection<Integer> userIds) {
        if (userIds.isEmpty()) {
            return java.util.Map.of();
        }
        java.util.Map<Integer, Set<String>> keys = new java.util.HashMap<>();
        for (Object[] row : permissionJpaRepository.findGlobalPermissionKeysOfUsers(userIds)) {
            keys.computeIfAbsent(NativeValues.integer(row[0]), id -> new HashSet<>()).add(NativeValues.text(row[1]));
        }
        return keys;
    }

    @Override
    public Set<String> findActivePermissionKeys(@NonNull Integer userId, Integer competitionId,
                                                @NonNull Set<Integer> activeRoleIds, @NonNull Set<Integer> blockedJuniors) {
        if (activeRoleIds.isEmpty()) {
            return Set.of();
        }
        String activeKey = new java.util.TreeSet<>(activeRoleIds) + ":blocked" + new java.util.TreeSet<>(blockedJuniors);
        return requestCache.get(userId, competitionId + ":active" + activeKey,
            () -> new HashSet<>(permissionJpaRepository.findActivePermissionKeys(userId, competitionId, activeRoleIds,
                NativeValues.intArray(blockedJuniors))));
    }

    @Override
    public Set<String> findScopableKeysOfRole(@NonNull Integer roleId) {
        return new HashSet<>(permissionJpaRepository.findScopableKeysOfRole(roleId));
    }

    @Override
    public Set<String> findNonScopableKeysOfRole(@NonNull Integer roleId) {
        return new HashSet<>(permissionJpaRepository.findNonScopableKeysOfRole(roleId));
    }

    @Override
    public Set<String> findKeysOfRole(@NonNull Integer roleId) {
        return new HashSet<>(permissionJpaRepository.findKeysOfRole(roleId));
    }

    @Override
    public Set<String> findEffectiveKeysOfRole(@NonNull Integer roleId) {
        return new HashSet<>(permissionJpaRepository.findEffectiveKeysOfRole(roleId));
    }

    @Override
    public long countUsersHoldingAll(@NonNull Set<String> keys) {
        // A native query: write pending changes of this transaction first, so it counts them.
        permissionJpaRepository.flush();
        return permissionJpaRepository.countUsersHoldingAll(keys, keys.size());
    }
}
