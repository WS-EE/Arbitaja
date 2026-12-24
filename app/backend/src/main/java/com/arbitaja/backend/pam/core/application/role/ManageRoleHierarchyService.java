package com.arbitaja.backend.pam.core.application.role;

import com.arbitaja.backend.pam.core.application.access.AccessAdministrationRules;
import com.arbitaja.backend.pam.core.application.access.CurrentActor;
import com.arbitaja.backend.pam.core.application.audit.AuditTrail;
import com.arbitaja.backend.pam.core.application.sod.SeparationOfDuties;
import com.arbitaja.backend.pam.core.domain.enums.AuditAction;
import com.arbitaja.backend.pam.core.domain.exception.EntityNotFoundException;
import com.arbitaja.backend.pam.core.domain.exception.HierarchyException;
import com.arbitaja.backend.pam.core.domain.model.AuditEvent;
import com.arbitaja.backend.pam.core.domain.model.Role;
import com.arbitaja.backend.pam.core.domain.model.RoleHierarchy;
import com.arbitaja.backend.pam.core.domain.model.RoleRef;
import com.arbitaja.backend.pam.core.port.in.role.ManageRoleHierarchyUseCase;
import com.arbitaja.backend.pam.core.port.out.permission.PermissionRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.role.RoleHierarchyRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.role.RoleRepositoryPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * AddInheritance and DeleteInheritance (spec 0005 phase 5). A pair is refused if it links a role
 * to itself (400), closes a cycle or is already implied by the hierarchy (409), or gives
 * permissions the actor doesn't hold (403). Removing pairs runs the lock-out rule. Every change
 * is audited.
 */
@Service
@RequiredArgsConstructor
@Log4j2
@Transactional
public class ManageRoleHierarchyService implements ManageRoleHierarchyUseCase {

    private final RoleRepositoryPort roleRepository;
    private final RoleHierarchyRepositoryPort hierarchyRepository;
    private final PermissionRepositoryPort permissionRepository;
    private final CurrentActor currentActor;
    private final AccessAdministrationRules rules;
    private final AuditTrail auditTrail;
    private final SeparationOfDuties separationOfDuties;

    @Override
    @Transactional(readOnly = true)
    public RoleHierarchy hierarchy(Integer roleId) {
        Role role = requireRole(roleId);
        return new RoleHierarchy(role.getId(), role.getName(),
            hierarchyRepository.findJuniors(roleId), hierarchyRepository.findSeniors(roleId));
    }

    @Override
    public RoleHierarchy setJuniors(Integer roleId, List<Integer> juniorRoleIds) {
        log.info("Setting juniors {} of role {}", juniorRoleIds, roleId);
        CurrentActor.Actor actor = currentActor.require();
        Role senior = requireRole(roleId);

        hierarchyRepository.lockForEdit();
        Set<Integer> wanted = new LinkedHashSet<>(juniorRoleIds);
        List<RoleRef> current = hierarchyRepository.findJuniors(roleId);
        Set<Integer> currentIds = new LinkedHashSet<>();
        current.forEach(junior -> currentIds.add(junior.id()));

        List<Role> toAdd = new ArrayList<>();
        for (Integer juniorId : wanted) {
            if (!currentIds.contains(juniorId)) {
                if (juniorId.equals(roleId)) {
                    throw HierarchyException.selfLink(senior.getName());
                }
                toAdd.add(requireRole(juniorId));
            }
        }
        List<RoleRef> toRemove = current.stream().filter(junior -> !wanted.contains(junior.id())).toList();

        if (!toAdd.isEmpty()) {
            separationOfDuties.assertCanInherit(roleId, toAdd.stream().map(Role::getId).toList());
        }

        // Removals first, so the checks below see the hierarchy as it will be.
        for (RoleRef junior : toRemove) {
            hierarchyRepository.remove(roleId, junior.id());
            audit(AuditAction.ROLE_INHERITANCE_REMOVED, senior, junior.id(), junior.name());
        }
        for (Role junior : toAdd) {
            if (hierarchyRepository.findAllBelow(junior.getId()).contains(roleId)) {
                throw HierarchyException.cycle(senior.getName(), junior.getName());
            }
            if (hierarchyRepository.findAllBelow(roleId).contains(junior.getId())) {
                throw HierarchyException.redundant(senior.getName(), junior.getName());
            }
            // No escalation: users of the senior role gain everything the junior gives.
            rules.assertActorHolds(actor, permissionRepository.findEffectiveKeysOfRole(junior.getId()),
                "make role '" + senior.getName() + "' inherit '" + junior.getName() + "'");
            hierarchyRepository.add(roleId, junior.getId());
            audit(AuditAction.ROLE_INHERITANCE_ADDED, senior, junior.getId(), junior.getName());
        }
        if (!toAdd.isEmpty()) {
            // SSD counts authorized roles, so new juniors can break a static set for the senior's users.
            separationOfDuties.assertStaticSetsHoldForUsersOf(roleId);
        }
        if (!toRemove.isEmpty()) {
            rules.assertNotLockedOut();
        }
        return hierarchy(roleId);
    }

    private void audit(AuditAction action, Role senior, Integer juniorId, String juniorName) {
        auditTrail.record(AuditEvent.builder()
            .action(action)
            .roleId(senior.getId())
            .details(AuditEvent.details("role_name", senior.getName(),
                "junior_role_id", juniorId, "junior_role_name", juniorName)));
    }

    private Role requireRole(Integer roleId) {
        return roleRepository.findById(roleId).orElseThrow(() -> EntityNotFoundException.role(roleId));
    }
}
