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
 * session has active. Assignments and inheritance must also leave every dynamic set usable
 * with all switches off. A refusal rolls the transaction back.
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

    /** Keep inheritance stable from the permission checks through the assignment and set checks. */
    public void lockForAssignment() {
        hierarchyRepository.lockForEdit();
    }

    public void assertAssignmentsAllowed(Integer userId) {
        assertSetsHold(Set.of(userId), constraints.findAll());
    }

    /** New juniors can give extra roles to users of the senior or any of its ancestors. */
    public void assertSetsHoldForUsersOf(Integer roleId) {
        List<SodConstraint> sets = constraints.findAll();
        if (!sets.isEmpty()) {
            assertSetsHold(usersOf(Set.of(roleId)), sets);
        }
    }

    private void assertSetsHold(Collection<Integer> userIds, List<SodConstraint> sets) {
        if (sets.isEmpty()) {
            return;
        }
        List<SodConstraint> statics = sets.stream().filter(s -> s.kind() == SodKind.STATIC).toList();
        List<SodConstraint> dynamic = sets.stream().filter(s -> s.kind() == SodKind.DYNAMIC).toList();
        Set<Integer> members = roleIds(dynamic);
        Map<Integer, Set<Integer>> granted = new HashMap<>();
        for (Integer userId : userIds) {
            List<RoleAssignment> assignments = userRoleRepository.findByUserId(userId);
            List<Breach> conflicts = breaches(statics, assignments, granted);
            if (!conflicts.isEmpty()) {
                Breach breach = conflicts.getFirst();
                throw SodException.staticBreach(assignments.getFirst().username(), breach.constraint().name(),
                    breach.constraint().cardinality(), breach.roles());
            }
            List<RoleAssignment> automatic = activeAssignments(assignments, members, Set.of());
            for (Breach breach : breaches(dynamic, automatic, granted)) {
                throw automaticBreach(automatic, breach);
            }
        }
    }

    /**
     * Check the proposed configuration with no roles switched on. Removing a role from its
     * last dynamic set makes it automatic, so it can also break another set through inheritance.
     * Ignore unrelated old conflicts so administrators can repair them one at a time.
     */
    public void assertDynamicChange(SodConstraint previous, SodConstraint proposed) {
        boolean wasDynamic = previous != null && previous.kind() == SodKind.DYNAMIC;
        boolean isDynamic = proposed != null && proposed.kind() == SodKind.DYNAMIC;
        if (!wasDynamic && !isDynamic) {
            return;
        }
        List<SodConstraint> dynamic = new ArrayList<>(constraints.findByKind(SodKind.DYNAMIC));
        if (wasDynamic) {
            dynamic.removeIf(s -> s.id().equals(previous.id()));
        }
        Set<Integer> users = new LinkedHashSet<>();
        if (isDynamic) {
            dynamic.add(proposed);
            users.addAll(usersOf(proposed.roleIds()));
        }
        Set<Integer> members = roleIds(dynamic);
        Set<Integer> newlyAutomatic = new HashSet<>();
        if (wasDynamic && !dynamic.isEmpty()) {
            newlyAutomatic.addAll(previous.roleIds());
            newlyAutomatic.removeAll(members);
            newlyAutomatic.forEach(id -> userRoleRepository.findByRoleId(id).forEach(a -> users.add(a.userId())));
        }
        Map<Integer, Set<Integer>> granted = new HashMap<>();
        for (Integer userId : users) {
            List<RoleAssignment> automatic = activeAssignments(userRoleRepository.findByUserId(userId), members, Set.of());
            for (Breach breach : breaches(dynamic, automatic, granted)) {
                if (breach.constraint().equals(proposed) || !Collections.disjoint(breach.contributors(), newlyAutomatic)) {
                    throw automaticBreach(automatic, breach);
                }
            }
        }
    }

    private static SodException automaticBreach(List<RoleAssignment> assignments, Breach breach) {
        return SodException.automaticBreach(assignments.getFirst().username(), breach.constraint().name(), breach.roles());
    }

    private Set<Integer> usersOf(Set<Integer> members) {
        Set<Integer> users = new LinkedHashSet<>();
        Set<Integer> rolesAbove = new HashSet<>(members);
        members.forEach(id -> rolesAbove.addAll(hierarchyRepository.findAllAbove(id)));
        rolesAbove.forEach(id -> userRoleRepository.findByRoleId(id).forEach(a -> users.add(a.userId())));
        return users;
    }

    /** The usernames whose authorized roles already break the (proposed) static set. */
    public Set<String> usersBreaking(SodConstraint constraint) {
        Set<String> usernames = new TreeSet<>();
        Map<Integer, Set<Integer>> granted = new HashMap<>();
        for (Integer userId : usersOf(constraint.roleIds())) {
            List<RoleAssignment> assignments = userRoleRepository.findByUserId(userId);
            if (!breaches(List.of(constraint), assignments, granted).isEmpty()) {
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
    public ActiveRoleIds activeAssignedRoleIds(Integer userId) {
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
        List<RoleAssignment> assignments = activeAssignments(userRoleRepository.findByUserId(userId), members, chosen);
        Set<Integer> active = new HashSet<>();
        assignments.forEach(a -> active.add(a.roleId()));
        Map<Integer, Set<Integer>> granted = new HashMap<>();
        List<Breach> conflicts = breaches(dynamic, assignments, granted);
        if (!chosen.isEmpty()) {
            // An assignment, set or hierarchy edit can invalidate a previously valid selection.
            // Drop the choices that caused the conflict. Roles outside dynamic sets stay active.
            for (Breach breach : conflicts) {
                active.removeIf(id -> members.contains(id) && breach.contributors().contains(id));
            }
            Set<Integer> selected = new HashSet<>(active);
            selected.retainAll(members);
            if (!selected.equals(chosen)) {
                sessionRoles.setChosenDynamicRoleIds(selected);
                conflicts = breaches(dynamic, activeAssignments(assignments, members, selected), granted);
            }
        }
        // Old data can break a set even with every switch off. Keep the assigned roles and
        // their direct permissions, but stop inheritance at the conflicting juniors.
        Map<Integer, Set<Integer>> blocked = new HashMap<>();
        for (Breach breach : conflicts) {
            Set<Integer> ids = blocked.computeIfAbsent(breach.competitionId(), id -> new HashSet<>());
            breach.roles().forEach(role -> ids.add(role.id()));
        }
        return new ActiveRoleIds(active, blocked);
    }

    public record ActiveRoleIds(Set<Integer> assigned, Map<Integer, Set<Integer>> blockedByScope) {
        public Set<Integer> blockedJuniors(Integer competitionId) {
            return blockedByScope.getOrDefault(competitionId, blockedByScope.getOrDefault(null, Set.of()));
        }
    }

    private static List<RoleAssignment> activeAssignments(List<RoleAssignment> assignments, Set<Integer> members,
                                                           Set<Integer> chosen) {
        return assignments.stream()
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
        List<RoleAssignment> active = activeAssignments(userRoleRepository.findByUserId(userId), roleIds(dynamic),
            chosenDynamicRoleIds);
        for (Breach breach : breaches(dynamic, active, new HashMap<>())) {
            if (!Collections.disjoint(breach.contributors(), chosenDynamicRoleIds)) {
                throw SodException.dynamicBreach(breach.constraint().name(), breach.constraint().cardinality(), breach.roles());
            }
        }
    }

    /** Contributors are the assigned roles that grant one of the conflicting roles, directly or by inheritance. */
    private record Breach(SodConstraint constraint, List<RoleRef> roles, Set<Integer> contributors, Integer competitionId) {}

    /** Share each role's descendants within one validation, never across requests or hierarchy edits. */
    private List<Breach> breaches(List<SodConstraint> sets, List<RoleAssignment> assignments,
                                  Map<Integer, Set<Integer>> granted) {
        if (sets.isEmpty()) {
            return List.of();
        }
        Map<Integer, Set<Integer>> byScope = new HashMap<>();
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
        for (var scope : byScope.entrySet()) {
            Set<Integer> assigned = new HashSet<>(global);
            assigned.addAll(scope.getValue());
            Set<Integer> authorized = new HashSet<>();
            assigned.forEach(id -> authorized.addAll(granted.get(id)));
            for (SodConstraint constraint : sets) {
                List<RoleRef> hits = constraint.breachedBy(authorized);
                if (!hits.isEmpty()) {
                    Set<Integer> contributors = new HashSet<>(assigned);
                    contributors.removeIf(id -> Collections.disjoint(granted.get(id), constraint.roleIds()));
                    conflicts.add(new Breach(constraint, hits, contributors, scope.getKey()));
                }
            }
        }
        return conflicts;
    }
}
