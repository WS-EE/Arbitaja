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

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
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
            List<Breach> conflicts = breaches(statics, assignments);
            if (!conflicts.isEmpty()) {
                Breach breach = conflicts.getFirst();
                throw SodException.staticBreach(assignments.getFirst().username(), breach.constraint().name(),
                    breach.constraint().cardinality(), breach.roles());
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
            if (!breaches(List.of(constraint), assignments).isEmpty()) {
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
        if (sessionRoles.isApiKeyRequest()) {
            return null;
        }
        List<SodConstraint> dynamic = constraints.findByKind(SodKind.DYNAMIC);
        Set<Integer> chosen = sessionRoles.chosenDynamicRoleIds();
        if (dynamic.isEmpty()) {
            if (!chosen.isEmpty()) {
                sessionRoles.setChosenDynamicRoleIds(Set.of());
            }
            return null;
        }
        Set<Integer> members = roleIds(dynamic);
        List<RoleAssignment> assignments = activeAssignments(userId, members, chosen);
        Set<Integer> active = new HashSet<>();
        assignments.forEach(a -> active.add(a.roleId()));
        if (!chosen.isEmpty()) {
            // An assignment, set or hierarchy edit can invalidate a previously valid selection.
            // Drop the choices that caused the conflict. Roles outside dynamic sets stay active.
            for (Breach breach : breaches(dynamic, assignments)) {
                active.removeIf(id -> members.contains(id) && breach.contributors().contains(id));
            }
            Set<Integer> selected = new HashSet<>(active);
            selected.retainAll(members);
            if (!selected.equals(chosen)) {
                sessionRoles.setChosenDynamicRoleIds(selected);
            }
        }
        return active;
    }

    private List<RoleAssignment> activeAssignments(Integer userId, Set<Integer> members, Set<Integer> chosen) {
        return userRoleRepository.findByUserId(userId).stream()
            .filter(a -> !members.contains(a.roleId()) || chosen.contains(a.roleId()))
            .toList();
    }

    /** Every role that belongs to some dynamic set. */
    public Set<Integer> dynamicRoleIds() {
        return roleIds(constraints.findByKind(SodKind.DYNAMIC));
    }

    private static Set<Integer> roleIds(List<SodConstraint> constraints) {
        Set<Integer> ids = new HashSet<>();
        constraints.forEach(c -> ids.addAll(c.roleIds()));
        return ids;
    }

    /**
     * 409 if activating these dynamic-set roles (with every always-active assignment) would put
     * a dynamic set's cardinality of roles active in one scope.
     */
    public void assertDynamicSetsHold(Integer userId, Set<Integer> chosenDynamicRoleIds) {
        List<SodConstraint> dynamic = constraints.findByKind(SodKind.DYNAMIC);
        List<RoleAssignment> active = activeAssignments(userId, roleIds(dynamic), chosenDynamicRoleIds);
        List<Breach> conflicts = breaches(dynamic, active);
        if (!conflicts.isEmpty()) {
            Breach breach = conflicts.getFirst();
            throw SodException.dynamicBreach(breach.constraint().name(), breach.constraint().cardinality(), breach.roles());
        }
    }

    /** Contributors are the assigned roles that grant one of the conflicting roles, directly or by inheritance. */
    private record Breach(SodConstraint constraint, List<RoleRef> roles, Set<Integer> contributors) {}

    private List<Breach> breaches(List<SodConstraint> sets, List<RoleAssignment> assignments) {
        Map<Integer, Set<Integer>> byScope = new HashMap<>();
        Map<Integer, Set<Integer>> granted = new HashMap<>();
        for (RoleAssignment assignment : assignments) {
            byScope.computeIfAbsent(assignment.competitionId(), id -> new HashSet<>()).add(assignment.roleId());
            granted.computeIfAbsent(assignment.roleId(), id -> {
                Set<Integer> roles = new HashSet<>(hierarchyRepository.findAllBelow(id));
                roles.add(id);
                return roles;
            });
        }
        List<Breach> conflicts = new ArrayList<>();
        Set<Integer> global = byScope.getOrDefault(null, Set.of());
        for (Set<Integer> scoped : byScope.values()) {
            Set<Integer> assigned = new HashSet<>(global);
            assigned.addAll(scoped);
            Set<Integer> authorized = new HashSet<>();
            assigned.forEach(id -> authorized.addAll(granted.get(id)));
            for (SodConstraint constraint : sets) {
                List<RoleRef> hits = constraint.breachedBy(authorized);
                if (!hits.isEmpty()) {
                    Set<Integer> contributors = new HashSet<>(assigned);
                    contributors.removeIf(id -> Collections.disjoint(granted.get(id), constraint.roleIds()));
                    conflicts.add(new Breach(constraint, hits, contributors));
                }
            }
        }
        return conflicts;
    }
}
