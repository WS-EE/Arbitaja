package com.arbitaja.backend.pam.core.application.sod;

import com.arbitaja.backend.pam.core.domain.enums.SodKind;
import com.arbitaja.backend.pam.core.domain.exception.SodException;
import com.arbitaja.backend.pam.core.domain.model.RoleAssignment;
import com.arbitaja.backend.pam.core.domain.model.RoleRef;
import com.arbitaja.backend.pam.core.domain.model.SodConstraint;
import com.arbitaja.backend.pam.core.port.out.role.RoleHierarchyRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.role.UserRoleRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.session.SessionRolesPort;
import com.arbitaja.backend.pam.core.port.out.sod.SodConstraintRepositoryPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Separation of duties (spec 0005 phase 6). SSD: a user's authorized roles (assigned roles and
 * every role below them) in any one scope must not include a static set's cardinality of its
 * roles; a competition's scope includes the global assignments. DSD: the same for the roles a
 * session has active. Callers run the SSD check after their change, inside its transaction, so a
 * refusal rolls the change back.
 */
@Component
@RequiredArgsConstructor
public class SeparationOfDuties {

    private final SodConstraintRepositoryPort constraints;
    private final UserRoleRepositoryPort userRoleRepository;
    private final RoleHierarchyRepositoryPort hierarchyRepository;
    private final SessionRolesPort sessionRoles;

    /** Each ancestor of the senior role would inherit each descendant of the new juniors. */
    public void assertCanInherit(Integer seniorId, List<Integer> newJuniors) {
        List<SodConstraint> dynamic = constraints.findByKind(SodKind.DYNAMIC);
        if (dynamic.isEmpty()) {
            return;
        }
        Set<Integer> seniors = new HashSet<>(hierarchyRepository.findAllAbove(seniorId));
        seniors.add(seniorId);
        Set<Integer> juniors = new HashSet<>(newJuniors);
        newJuniors.forEach(id -> juniors.addAll(hierarchyRepository.findAllBelow(id)));
        dynamic.forEach(set -> set.assertNoInheritance(seniors, juniors));
    }

    /** 409 if any of the users breaks a static set. */
    public void assertStaticSetsHold(Collection<Integer> userIds) {
        List<SodConstraint> statics = constraints.findByKind(SodKind.STATIC);
        if (statics.isEmpty()) {
            return;
        }
        for (Integer userId : userIds) {
            List<RoleAssignment> assignments = userRoleRepository.findByUserId(userId);
            for (SodConstraint constraint : statics) {
                List<RoleRef> breach = breach(constraint, assignments);
                if (!breach.isEmpty()) {
                    throw SodException.staticBreach(assignments.get(0).username(), constraint.name(),
                        constraint.cardinality(), breach);
                }
            }
        }
    }

    /** 409 if any user authorized for the role (directly or through a senior) breaks a static set. */
    public void assertStaticSetsHoldForUsersOf(Integer roleId) {
        if (constraints.findByKind(SodKind.STATIC).isEmpty()) {
            return;
        }
        Set<Integer> roles = new HashSet<>(hierarchyRepository.findAllAbove(roleId));
        roles.add(roleId);
        Set<Integer> users = new LinkedHashSet<>();
        roles.forEach(id -> userRoleRepository.findByRoleId(id).forEach(a -> users.add(a.userId())));
        assertStaticSetsHold(users);
    }

    /** The usernames whose authorized roles already break the (proposed) static set. */
    public Set<String> usersBreaking(SodConstraint constraint) {
        Set<String> usernames = new TreeSet<>();
        Set<Integer> users = new LinkedHashSet<>();
        Set<Integer> members = constraint.roleIds();
        Set<Integer> rolesAbove = new HashSet<>(members);
        members.forEach(id -> rolesAbove.addAll(hierarchyRepository.findAllAbove(id)));
        rolesAbove.forEach(id -> userRoleRepository.findByRoleId(id).forEach(a -> users.add(a.userId())));
        for (Integer userId : users) {
            List<RoleAssignment> assignments = userRoleRepository.findByUserId(userId);
            if (!breach(constraint, assignments).isEmpty()) {
                usernames.add(assignments.get(0).username());
            }
        }
        return usernames;
    }

    /**
     * The roles active in the current session among the user's assignments: every assigned role
     * that isn't in a dynamic set, plus the dynamic-set roles the session switched on. With no
     * dynamic sets, or for an API key, {@code null}: every assignment is active.
     */
    public Set<Integer> activeAssignedRoleIds(Integer userId) {
        Set<Integer> dynamicMembers = dynamicRoleIds();
        if (dynamicMembers.isEmpty() || sessionRoles.isApiKeyRequest()) {
            return null;
        }
        Set<Integer> chosen = sessionRoles.chosenDynamicRoleIds();
        Set<Integer> active = new HashSet<>();
        for (RoleAssignment assignment : userRoleRepository.findByUserId(userId)) {
            if (!dynamicMembers.contains(assignment.roleId()) || chosen.contains(assignment.roleId())) {
                active.add(assignment.roleId());
            }
        }
        return active;
    }

    /** Every role that belongs to some dynamic set. */
    public Set<Integer> dynamicRoleIds() {
        Set<Integer> ids = new HashSet<>();
        constraints.findByKind(SodKind.DYNAMIC).forEach(c -> ids.addAll(c.roleIds()));
        return ids;
    }

    /**
     * 409 if activating these dynamic-set roles (with every always-active assignment) would put
     * a dynamic set's cardinality of roles active in one scope.
     */
    public void assertDynamicSetsHold(Integer userId, Set<Integer> chosenDynamicRoleIds) {
        Set<Integer> dynamicMembers = dynamicRoleIds();
        List<RoleAssignment> active = userRoleRepository.findByUserId(userId).stream()
            .filter(a -> !dynamicMembers.contains(a.roleId()) || chosenDynamicRoleIds.contains(a.roleId()))
            .toList();
        for (SodConstraint constraint : constraints.findByKind(SodKind.DYNAMIC)) {
            List<RoleRef> breach = breach(constraint, active);
            if (!breach.isEmpty()) {
                throw SodException.dynamicBreach(constraint.name(), constraint.cardinality(), breach);
            }
        }
    }

    /** The members of the set the assignments authorize in their worst scope, if they reach the cardinality. */
    private List<RoleRef> breach(SodConstraint constraint, List<RoleAssignment> assignments) {
        Set<Integer> scopes = new HashSet<>();
        scopes.add(null);
        assignments.forEach(a -> scopes.add(a.competitionId()));
        for (Integer scope : scopes) {
            Set<Integer> authorized = new HashSet<>();
            for (RoleAssignment assignment : assignments) {
                if (assignment.competitionId() == null || assignment.competitionId().equals(scope)) {
                    authorized.add(assignment.roleId());
                    authorized.addAll(hierarchyRepository.findAllBelow(assignment.roleId()));
                }
            }
            List<RoleRef> hits = constraint.breachedBy(authorized);
            if (!hits.isEmpty()) {
                return hits;
            }
        }
        return List.of();
    }
}
