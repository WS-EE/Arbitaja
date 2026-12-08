package com.arbitaja.backend.pam.core.application.role;

import com.arbitaja.backend.pam.core.application.access.AccessAdministrationRules;
import com.arbitaja.backend.pam.core.domain.enums.AuditAction;
import com.arbitaja.backend.pam.core.domain.exception.EntityNotFoundException;
import com.arbitaja.backend.pam.core.domain.model.Role;
import com.arbitaja.backend.pam.core.domain.model.RolePermission;
import com.arbitaja.backend.pam.core.port.in.role.ManageRolePermissionsUseCase;
import com.arbitaja.backend.pam.core.port.out.role.RolePermissionRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.role.RoleRepositoryPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * GrantPermission and RevokePermission: sets a role's permissions, under the escalation and
 * lock-out rules, and records each change in the audit trail.
 */
@Service
@RequiredArgsConstructor
@Log4j2
@Transactional
public class ManageRolePermissionsService implements ManageRolePermissionsUseCase {

    private final RoleRepositoryPort roleRepository;
    private final RolePermissionRepositoryPort rolePermissionRepository;
    private final RoleGrants grants;
    private final AccessAdministrationRules rules;

    @Override
    public Role overwriteRolePermissions(Integer roleId, List<Integer> permissionIds) {
        log.info("Overwriting permissions {} for role {}", permissionIds, roleId);

        Role role = roleRepository.findById(roleId)
            .orElseThrow(() -> new EntityNotFoundException("Role not found with id: " + roleId));

        List<RolePermission> current = rolePermissionRepository.findByRoleId(roleId);
        Set<Integer> wanted = new LinkedHashSet<>(permissionIds);

        List<RolePermission> toRevoke = current.stream()
            .filter(rp -> !wanted.contains(rp.getPermission().getId()))
            .toList();
        List<Integer> toGrant = wanted.stream()
            .filter(pid -> current.stream().noneMatch(rp -> rp.getPermission().getId().equals(pid)))
            .toList();

        grants.grant(role, toGrant);

        rolePermissionRepository.deleteByIds(toRevoke.stream().map(RolePermission::getId).toList());
        for (RolePermission revoked : toRevoke) {
            grants.recordPermissionChange(AuditAction.PERMISSION_REVOKED, role, revoked.getPermission());
        }
        if (!toRevoke.isEmpty()) {
            rules.assertNotLockedOut();
        }

        return roleRepository.findById(roleId)
            .orElseThrow(() -> new EntityNotFoundException("Role not found with id: " + roleId));
    }

}
