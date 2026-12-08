package com.arbitaja.backend.pam.core.application.review;

import com.arbitaja.backend.pam.core.application.permission.EffectivePermissions;
import com.arbitaja.backend.pam.core.domain.exception.EntityNotFoundException;
import com.arbitaja.backend.pam.core.domain.model.Permission;
import com.arbitaja.backend.pam.core.domain.model.RoleAssignment;
import com.arbitaja.backend.pam.core.domain.model.RoleRef;
import com.arbitaja.backend.pam.core.port.out.role.RoleHierarchyRepositoryPort;
import com.arbitaja.backend.pam.core.port.in.review.ReviewAccessUseCase;
import com.arbitaja.backend.pam.core.port.out.permission.PermissionRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.role.RoleRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.role.UserRoleRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.user.UserRepositoryPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ReviewAccessService implements ReviewAccessUseCase {

    private final RoleRepositoryPort roleRepository;
    private final UserRepositoryPort userRepository;
    private final UserRoleRepositoryPort userRoleRepository;
    private final PermissionRepositoryPort permissionRepository;
    private final EffectivePermissions effectivePermissions;
    private final RoleHierarchyRepositoryPort hierarchyRepository;

    @Override
    public List<RoleAssignment> assignedUsers(Integer roleId, boolean inherited) {
        requireRole(roleId);
        List<RoleAssignment> result = new ArrayList<>(userRoleRepository.findByRoleId(roleId));
        if (inherited) {
            hierarchyRepository.findAllAbove(roleId).stream().sorted()
                .forEach(seniorId -> result.addAll(userRoleRepository.findByRoleId(seniorId)));
        }
        return result;
    }

    @Override
    public List<RoleAssignment> assignedRoles(Integer userId, boolean inherited) {
        requireUser(userId);
        List<RoleAssignment> assignments = userRoleRepository.findByUserId(userId);
        if (!inherited) {
            return assignments;
        }
        // Every role below each assignment, in its scope; a role reached twice in one scope is listed once.
        List<RoleAssignment> result = new ArrayList<>(assignments);
        Set<String> seen = new HashSet<>();
        assignments.forEach(a -> seen.add(a.roleId() + ":" + a.competitionId()));
        for (RoleAssignment assignment : assignments) {
            Deque<Integer> queue = new ArrayDeque<>(List.of(assignment.roleId()));
            while (!queue.isEmpty()) {
                for (RoleRef junior : hierarchyRepository.findJuniors(queue.poll())) {
                    if (seen.add(junior.id() + ":" + assignment.competitionId())) {
                        result.add(assignment.inheritedAs(junior));
                        queue.add(junior.id());
                    }
                }
            }
        }
        return result;
    }

    @Override
    public List<Permission> rolePermissions(Integer roleId, String objectType, boolean inherited) {
        requireRole(roleId);
        Set<String> keys = inherited
            ? permissionRepository.findEffectiveKeysOfRole(roleId)
            : permissionRepository.findKeysOfRole(roleId);
        return permissionsWithKeys(keys).stream()
            .filter(p -> objectType == null || objectType.isBlank() || objectType.equals(p.getObjectType()))
            .toList();
    }

    @Override
    public List<Permission> userPermissions(Integer userId, Integer competitionId) {
        requireUser(userId);
        return permissionsWithKeys(effectivePermissions.keysOf(userId, competitionId));
    }

    private List<Permission> permissionsWithKeys(Set<String> keys) {
        return permissionRepository.findAll().stream()
            .filter(p -> keys.contains(p.getKey()))
            .sorted(Comparator.comparing(Permission::getObjectType).thenComparing(Permission::getKey))
            .toList();
    }

    private void requireRole(Integer roleId) {
        roleRepository.findById(roleId).orElseThrow(() -> EntityNotFoundException.role(roleId));
    }

    private void requireUser(Integer userId) {
        userRepository.findById(userId).orElseThrow(() -> EntityNotFoundException.user(userId));
    }
}
