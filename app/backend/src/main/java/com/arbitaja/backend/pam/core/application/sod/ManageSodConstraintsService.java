package com.arbitaja.backend.pam.core.application.sod;

import com.arbitaja.backend.pam.core.application.audit.AuditTrail;
import com.arbitaja.backend.pam.core.domain.enums.AuditAction;
import com.arbitaja.backend.pam.core.domain.enums.SodKind;
import com.arbitaja.backend.pam.core.domain.exception.EntityNotFoundException;
import com.arbitaja.backend.pam.core.domain.exception.SodException;
import com.arbitaja.backend.pam.core.domain.model.AuditEvent;
import com.arbitaja.backend.pam.core.domain.model.Role;
import com.arbitaja.backend.pam.core.domain.model.RoleRef;
import com.arbitaja.backend.pam.core.domain.model.SodConstraint;
import com.arbitaja.backend.pam.core.port.in.sod.ManageSodConstraintsUseCase;
import com.arbitaja.backend.pam.core.port.out.role.RoleHierarchyRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.role.RoleRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.sod.SodConstraintRepositoryPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Static and dynamic separation-of-duties sets. A set needs a unique name and 2 ≤ cardinality ≤
 * its number of roles (400); a dynamic set can't hold a role and one it inherits (400); a static
 * set or the automatic roles of a dynamic set cannot already break its limit (409). Audited.
 */
@Service
@RequiredArgsConstructor
@Log4j2
@Transactional
public class ManageSodConstraintsService implements ManageSodConstraintsUseCase {

    private final SodConstraintRepositoryPort constraints;
    private final RoleRepositoryPort roleRepository;
    private final RoleHierarchyRepositoryPort hierarchyRepository;
    private final SeparationOfDuties separationOfDuties;
    private final AuditTrail auditTrail;

    @Override
    @Transactional(readOnly = true)
    public List<SodConstraint> list() {
        return constraints.findAll();
    }

    @Override
    @Transactional(readOnly = true)
    public SodConstraint get(Integer id) {
        return constraints.findById(id).orElseThrow(() -> new EntityNotFoundException("Separation-of-duties set not found with id: " + id));
    }

    @Override
    public SodConstraint create(SodCommand command) {
        log.info("Creating separation-of-duties set {}", command.name());
        Integer id = save(null, command);
        return audited(AuditAction.SOD_CONSTRAINT_CREATED, get(id));
    }

    @Override
    public SodConstraint update(Integer id, SodCommand command) {
        log.info("Updating separation-of-duties set {}", id);
        save(id, command);
        return audited(AuditAction.SOD_CONSTRAINT_UPDATED, get(id));
    }

    @Override
    public void delete(Integer id) {
        hierarchyRepository.lockForEdit();
        SodConstraint constraint = get(id);
        separationOfDuties.assertDynamicChange(constraint, null);
        constraints.delete(id);
        audited(AuditAction.SOD_CONSTRAINT_DELETED, constraint);
    }

    private Integer save(Integer id, SodCommand command) {
        hierarchyRepository.lockForEdit();
        SodConstraint previous = id == null ? null : get(id);
        String name = command.name().trim();
        if (name.isEmpty()) {
            throw new IllegalArgumentException("A separation-of-duties set needs a name");
        }
        if (constraints.existsByName(name, id)) {
            throw SodException.duplicateName(name);
        }
        Set<Integer> roleIds = new LinkedHashSet<>(command.roleIds());
        List<RoleRef> roles = new ArrayList<>();
        for (Integer roleId : roleIds) {
            Role role = roleRepository.findById(roleId).orElseThrow(() -> EntityNotFoundException.role(roleId));
            roles.add(new RoleRef(role.getId(), role.getName()));
        }
        if (command.cardinality() < 2 || command.cardinality() > roles.size()) {
            throw SodException.invalidCardinality(command.cardinality(), roles.size());
        }
        SodConstraint proposed = new SodConstraint(id, name, command.kind(), command.cardinality(), roles, null, null);
        if (command.kind() == SodKind.DYNAMIC) {
            for (RoleRef senior : roles) {
                proposed.assertNoInheritance(Set.of(senior.id()), hierarchyRepository.findAllBelow(senior.id()));
            }
        } else {
            Set<String> breaking = separationOfDuties.usersBreaking(proposed);
            if (!breaking.isEmpty()) {
                throw SodException.brokenByUsers(name, breaking);
            }
        }
        separationOfDuties.assertDynamicChange(previous, proposed);
        return constraints.save(id, name, command.kind(), command.cardinality(), roleIds);
    }

    private SodConstraint audited(AuditAction action, SodConstraint constraint) {
        auditTrail.record(AuditEvent.builder()
            .action(action)
            .details(AuditEvent.details("sod_constraint_id", constraint.id(), "sod_constraint_name", constraint.name(),
                "kind", constraint.kind().dbValue(), "cardinality", constraint.cardinality(),
                "role_names", String.join(", ", constraint.roles().stream().map(RoleRef::name).toList()))));
        return constraint;
    }
}
