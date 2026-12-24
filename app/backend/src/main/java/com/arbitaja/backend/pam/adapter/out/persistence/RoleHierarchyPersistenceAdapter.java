package com.arbitaja.backend.pam.adapter.out.persistence;

import com.arbitaja.backend.common.persistence.NativeValues;

import com.arbitaja.backend.pam.adapter.out.persistence.repository.RoleHierarchyJpaRepository;
import com.arbitaja.backend.pam.core.domain.model.RoleRef;
import com.arbitaja.backend.pam.core.port.out.role.RoleHierarchyRepositoryPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Component
@RequiredArgsConstructor
public class RoleHierarchyPersistenceAdapter implements RoleHierarchyRepositoryPort {

    private final RoleHierarchyJpaRepository repository;
    private final EffectivePermissionsRequestCache requestCache;

    @Override
    public void lockForEdit() {
        repository.lockForEdit();
        // A concurrent edit can commit while this request waits for the lock.
        requestCache.clear();
    }

    @Override
    public List<RoleRef> findJuniors(@NonNull Integer roleId) {
        return toRefs(repository.findJuniors(roleId));
    }

    @Override
    public List<RoleRef> findSeniors(@NonNull Integer roleId) {
        return toRefs(repository.findSeniors(roleId));
    }

    @Override
    public Set<Integer> findAllBelow(@NonNull Integer roleId) {
        return new HashSet<>(repository.findAllBelow(roleId));
    }

    @Override
    public Set<Integer> findAllAbove(@NonNull Integer roleId) {
        return new HashSet<>(repository.findAllAbove(roleId));
    }

    @Override
    public void add(@NonNull Integer seniorRoleId, @NonNull Integer juniorRoleId) {
        repository.insertPair(seniorRoleId, juniorRoleId);
        requestCache.clear();
    }

    @Override
    public void remove(@NonNull Integer seniorRoleId, @NonNull Integer juniorRoleId) {
        repository.deletePair(seniorRoleId, juniorRoleId);
        requestCache.clear();
    }

    private static List<RoleRef> toRefs(List<Object[]> rows) {
        return rows.stream()
            .map(row -> new RoleRef(NativeValues.integer(row[0]), NativeValues.text(row[1])))
            .toList();
    }
}
