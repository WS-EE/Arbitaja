package com.arbitaja.backend.pam.core.application.role;

import com.arbitaja.backend.pam.core.domain.enums.RoleScope;
import com.arbitaja.backend.pam.core.domain.exception.ScopeException;
import com.arbitaja.backend.pam.core.port.out.permission.PermissionRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.role.UserRoleRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.role.RoleHierarchyRepositoryPort;
import com.arbitaja.backend.pam.core.domain.model.RoleRef;
import java.util.Set;
import java.util.TreeSet;
import com.arbitaja.backend.pam.core.application.audit.AuditTrail;
import com.arbitaja.backend.pam.core.domain.enums.AuditAction;
import com.arbitaja.backend.pam.core.domain.model.AuditEvent;
import com.arbitaja.backend.pam.core.domain.exception.DuplicateEntityException;
import com.arbitaja.backend.pam.core.domain.exception.EntityInUseException;
import com.arbitaja.backend.pam.core.domain.exception.EntityNotFoundException;
import com.arbitaja.backend.pam.core.domain.model.Role;
import com.arbitaja.backend.pam.core.port.in.role.CreateRoleUseCase;
import com.arbitaja.backend.pam.core.port.out.role.RoleRepositoryPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * Application service implementing role creation and update use cases.
 */
@Service
@RequiredArgsConstructor
@Log4j2
@Transactional
public class CreateRoleService implements CreateRoleUseCase {

    private final RoleRepositoryPort roleRepository;
    private final UserRoleRepositoryPort userRoleRepository;
    private final PermissionRepositoryPort permissionRepository;
    private final RoleGrants roleGrants;
    private final AuditTrail auditTrail;
    private final RoleHierarchyRepositoryPort hierarchyRepository;
    private final com.arbitaja.backend.pam.core.port.out.sod.SodConstraintRepositoryPort sodConstraints;
    private final Clock clock;

    @Override
    public Role createRole(RoleCommand command) {
        log.info("Creating new role: {}", command.name());

        assertNameFree(command.name(), null);
        Role role = Role.createNew(command.name(), clock.instant());
        role.setDescription(command.description());
        if (command.assignableScope() != null) {
            role.setAssignableScope(command.assignableScope());
        }
        Role savedRole = roleRepository.save(role);
        auditTrail.record(AuditEvent.builder()
            .action(AuditAction.ROLE_CREATED)
            .roleId(savedRole.getId())
            .details(AuditEvent.details("role_name", savedRole.getName())));

        List<Integer> permissionIds = command.permissionIds();
        if (permissionIds == null || permissionIds.isEmpty()) {
            return savedRole;
        }
        roleGrants.grant(savedRole, new LinkedHashSet<>(permissionIds));
        return roleRepository.findById(savedRole.getId()).orElse(savedRole);
    }

    @Override
    public Role updateRole(Integer id, RoleCommand command) {
        log.info("Updating role with id: {}", id);

        Role role = roleRepository.findById(id)
            .orElseThrow(() -> new EntityNotFoundException("Role not found with id: " + id));

        if (!role.getName().equals(command.name())) {
            if (role.isSystem()) {
                throw EntityInUseException.systemRoleRename(role.getName());
            }
            assertNameFree(command.name(), id);
        }
        RoleScope oldScope = role.getAssignableScope();
        if (command.assignableScope() != null && command.assignableScope() != oldScope) {
            assertScopeChangeAllowed(role, command.assignableScope());
            role.setAssignableScope(command.assignableScope());
        }
        String oldName = role.getName();
        role.setName(command.name());
        role.setDescription(command.description());
        role.setChangedAt(Timestamp.from(clock.instant()));

        Role saved = roleRepository.save(role);
        auditTrail.record(AuditEvent.builder()
            .action(AuditAction.ROLE_UPDATED)
            .roleId(id)
            .details(AuditEvent.details("role_name", saved.getName(),
                "old_role_name", oldName.equals(saved.getName()) ? null : oldName,
                "assignable_scope", oldScope == saved.getAssignableScope() ? null : saved.getAssignableScope().dbValue())));
        return saved;
    }

    @Override
    public void deleteRole(Integer id) {
        log.info("Deleting role with id: {}", id);

        Role role = roleRepository.findById(id)
            .orElseThrow(() -> new EntityNotFoundException("Role not found with id: " + id));

        if (role.isSystem()) {
            throw EntityInUseException.systemRoleDelete(role.getName());
        }
        long users = roleRepository.countUsersWithRole(id);
        if (users > 0) {
            throw EntityInUseException.roleAssigned(role.getName(), users);
        }
        // Deleting a junior would silently take its permissions from the seniors' users.
        List<RoleRef> seniors = hierarchyRepository.findSeniors(id);
        if (!seniors.isEmpty()) {
            throw EntityInUseException.roleInherited(role.getName(), seniors.stream().map(RoleRef::name).toList());
        }
        List<String> sets = sodConstraints.findNamesContainingRole(id);
        if (!sets.isEmpty()) {
            throw EntityInUseException.roleInSodSet(role.getName(), sets);
        }
        roleRepository.delete(role);
        auditTrail.record(AuditEvent.builder()
            .action(AuditAction.ROLE_DELETED)
            .roleId(id)
            .details(AuditEvent.details("role_name", role.getName())));
    }

    /** A scope change must not strand assignments, or leave a competition-only role with global-only keys. */
    private void assertScopeChangeAllowed(Role role, RoleScope newScope) {
        if (!newScope.allowsCompetition() && userRoleRepository.hasCompetitionAssignments(role.getId())) {
            throw ScopeException.scopeChangeBlocked(role.getName(),
                "it is assigned in competitions. Remove those assignments first.");
        }
        if (!newScope.allowsGlobal()) {
            if (userRoleRepository.hasGlobalAssignments(role.getId())) {
                throw ScopeException.scopeChangeBlocked(role.getName(),
                    "it is assigned globally. Remove those assignments first.");
            }
            Set<String> globalOnly = permissionRepository.findNonScopableKeysOfRole(role.getId());
            if (!globalOnly.isEmpty()) {
                throw ScopeException.scopeChangeBlocked(role.getName(),
                    "it holds permissions that work only globally: " + String.join(", ", new TreeSet<>(globalOnly)));
            }
        }
    }

    private void assertNameFree(String name, Integer ownId) {
        roleRepository.findByName(name)
            .filter(existing -> !existing.getId().equals(ownId))
            .ifPresent(existing -> {
                throw DuplicateEntityException.roleWithName(name);
            });
    }
}
