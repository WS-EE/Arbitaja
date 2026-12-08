package com.arbitaja.backend.pam.core.application.role;

import com.arbitaja.backend.pam.core.domain.exception.ScopeException;
import com.arbitaja.backend.pam.core.application.access.AccessAdministrationRules;
import com.arbitaja.backend.pam.core.application.access.CurrentActor;
import com.arbitaja.backend.pam.core.application.audit.AuditTrail;
import com.arbitaja.backend.pam.core.domain.enums.AuditAction;
import com.arbitaja.backend.pam.core.domain.exception.EntityNotFoundException;
import com.arbitaja.backend.pam.core.domain.model.AuditEvent;
import com.arbitaja.backend.pam.core.domain.model.Permission;
import com.arbitaja.backend.pam.core.domain.model.Role;
import com.arbitaja.backend.pam.core.domain.model.RolePermission;
import com.arbitaja.backend.pam.core.port.out.permission.PermissionRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.role.RolePermissionRepositoryPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.List;

/**
 * GrantPermission, shared by role creation and the role permission editor. Runs in the
 * caller's transaction.
 */
@Component
@RequiredArgsConstructor
public class RoleGrants {

    private final PermissionRepositoryPort permissionRepository;
    private final RolePermissionRepositoryPort rolePermissionRepository;
    private final CurrentActor currentActor;
    private final AccessAdministrationRules rules;
    private final AuditTrail auditTrail;

    /**
     * Grants permissions to a role after the escalation check, recording each grant. Also used
     * when a role is created with permissions.
     */
    public void grant(Role role, Collection<Integer> permissionIds) {
        if (permissionIds.isEmpty()) {
            return;
        }
        List<Permission> permissions = permissionIds.stream()
            .distinct()
            .map(pid -> permissionRepository.findById(pid)
                .orElseThrow(() -> new EntityNotFoundException("Permission not found with id: " + pid)))
            .toList();
        if (!role.getAssignableScope().allowsGlobal()) {
            List<String> globalOnly = permissions.stream().filter(p -> !p.isScopable()).map(Permission::getKey).sorted().toList();
            if (!globalOnly.isEmpty()) {
                throw ScopeException.notScopable(role.getName(), globalOnly);
            }
        }
        rules.assertActorHolds(currentActor.require(), permissions.stream().map(Permission::getKey).toList(),
            "grant these permissions to role '" + role.getName() + "'");

        for (Permission permission : permissions) {
            rolePermissionRepository.save(RolePermission.createNew(permission, role));
            recordPermissionChange(AuditAction.PERMISSION_GRANTED, role, permission);
        }
    }

    public void recordPermissionChange(AuditAction action, Role role, Permission permission) {
        auditTrail.record(AuditEvent.builder()
            .action(action)
            .roleId(role.getId())
            .permissionId(permission.getId())
            .details(AuditEvent.details("role_name", role.getName(), "permission_key", permission.getKey())));
    }
}
