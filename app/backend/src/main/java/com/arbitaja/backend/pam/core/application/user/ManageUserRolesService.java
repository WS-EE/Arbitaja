package com.arbitaja.backend.pam.core.application.user;

import com.arbitaja.backend.pam.core.application.access.AccessAdministrationRules;
import com.arbitaja.backend.pam.core.application.access.CurrentActor;
import com.arbitaja.backend.pam.core.application.audit.AuditTrail;
import com.arbitaja.backend.pam.core.application.sod.SeparationOfDuties;
import com.arbitaja.backend.pam.core.domain.enums.AuditAction;
import com.arbitaja.backend.pam.core.domain.exception.EntityNotFoundException;
import com.arbitaja.backend.pam.core.domain.exception.ScopeException;
import com.arbitaja.backend.pam.core.domain.model.AuditEvent;
import com.arbitaja.backend.pam.core.domain.model.Role;
import com.arbitaja.backend.pam.core.domain.model.RoleAssignment;
import com.arbitaja.backend.pam.core.domain.model.User;
import com.arbitaja.backend.pam.core.port.in.user.ManageUserRolesUseCase;
import com.arbitaja.backend.pam.core.port.out.competition.CompetitionScopePort;
import com.arbitaja.backend.pam.core.port.out.permission.PermissionRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.role.RoleRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.role.UserRoleRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.user.UserRepositoryPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * AssignUser and DeassignUser: sets a user's role assignments, globally or limited to one
 * competition, under the scope, conflict-of-interest, escalation, self-assignment and lock-out
 * rules, and records each change in the audit trail.
 */
@Service
@RequiredArgsConstructor
@Log4j2
@Transactional
public class ManageUserRolesService implements ManageUserRolesUseCase {

    private final UserRepositoryPort userRepository;
    private final RoleRepositoryPort roleRepository;
    private final UserRoleRepositoryPort userRoleRepository;
    private final PermissionRepositoryPort permissionRepository;
    private final CompetitionScopePort competitionScope;
    private final CurrentActor currentActor;
    private final AccessAdministrationRules rules;
    private final AuditTrail auditTrail;
    private final SeparationOfDuties separationOfDuties;

    /** A new assignment, checked and with the names needed for messages and the audit trail. */
    private record NewAssignment(Role role, Integer competitionId, String competitionName) {
    }

    @Override
    public User overwriteUserRoles(Integer userId, List<Assignment> assignments) {
        log.info("Overwriting role assignments {} for user {}", assignments, userId);
        return apply(userId, assignments, true);
    }

    @Override
    public User addAssignment(Integer userId, Assignment assignment) {
        log.info("Adding role assignment {} for user {}", assignment, userId);
        return apply(userId, List.of(assignment), false);
    }

    private User apply(Integer userId, List<Assignment> wantedList, boolean removeOthers) {
        CurrentActor.Actor actor = currentActor.require();
        separationOfDuties.lockForAssignment();
        User user = userRepository.findById(userId)
            .orElseThrow(() -> EntityNotFoundException.user(userId));

        Set<Assignment> wanted = new LinkedHashSet<>(wantedList);
        List<RoleAssignment> current = userRoleRepository.findByUserId(userId);
        Set<Assignment> currentKeys = new LinkedHashSet<>();
        current.forEach(assignment -> currentKeys.add(new Assignment(assignment.roleId(), assignment.competitionId())));

        List<NewAssignment> toAdd = new ArrayList<>();
        for (Assignment assignment : wanted) {
            if (!currentKeys.contains(assignment)) {
                toAdd.add(check(user, assignment));
            }
        }
        List<RoleAssignment> toRemove = removeOthers
            ? current.stream()
                .filter(assignment -> !wanted.contains(new Assignment(assignment.roleId(), assignment.competitionId())))
                .toList()
            : List.of();

        if (!toAdd.isEmpty()) {
            rules.assertNotSelf(actor, userId);
        }
        for (NewAssignment assignment : toAdd) {
            rules.assertActorHolds(actor, keysGivenBy(assignment.role().getId(), assignment.competitionId()),
                "assign role '" + assignment.role().getName() + "'" + in(assignment.competitionName()),
                assignment.competitionId());
        }
        if (!actor.id().equals(userId)) {
            // Taking an assignment from someone else needs what it gives, as adding it does (spec 0038).
            for (RoleAssignment assignment : toRemove) {
                rules.assertActorHolds(actor, keysGivenBy(assignment.roleId(), assignment.competitionId()),
                    "remove role '" + assignment.roleName() + "'" + in(assignment.competitionName())
                        + " from '" + user.getUsername() + "'",
                    assignment.competitionId());
            }
        }

        for (RoleAssignment assignment : toRemove) {
            userRoleRepository.deleteById(assignment.id());
            auditTrail.record(AuditEvent.builder()
                .action(AuditAction.ROLE_DEASSIGNED)
                .targetUserId(userId)
                .roleId(assignment.roleId())
                .competitionId(assignment.competitionId())
                .details(AuditEvent.details("username", user.getUsername(), "role_name", assignment.roleName(),
                    "competition_name", assignment.competitionName())));
        }
        for (NewAssignment assignment : toAdd) {
            userRoleRepository.assign(userId, assignment.role().getId(), assignment.competitionId(), actor.id());
            auditTrail.record(AuditEvent.builder()
                .action(AuditAction.ROLE_ASSIGNED)
                .targetUserId(userId)
                .roleId(assignment.role().getId())
                .competitionId(assignment.competitionId())
                .details(AuditEvent.details("username", user.getUsername(), "role_name", assignment.role().getName(),
                    "competition_name", assignment.competitionName())));
        }
        if (!toAdd.isEmpty()) {
            separationOfDuties.assertAssignmentsAllowed(userId);
        }
        if (!toRemove.isEmpty()) {
            rules.assertNotLockedOut();
        }

        return userRepository.findById(userId)
            .orElseThrow(() -> EntityNotFoundException.user(userId));
    }

    /**
     * What an assignment gives, the role's juniors included; a competition-scoped assignment gives only the
     * scopable keys.
     */
    private Set<String> keysGivenBy(Integer roleId, Integer competitionId) {
        return competitionId != null
            ? permissionRepository.findScopableKeysOfRole(roleId)
            : permissionRepository.findEffectiveKeysOfRole(roleId);
    }

    private static String in(String competitionName) {
        return competitionName != null ? " in '" + competitionName + "'" : "";
    }

    /** The role exists and may be assigned in this scope, and the user doesn't compete there. */
    private NewAssignment check(User user, Assignment assignment) {
        Role role = roleRepository.findById(assignment.roleId())
            .orElseThrow(() -> new EntityNotFoundException("Role not found with id: " + assignment.roleId()));
        Integer competitionId = assignment.competitionId();
        if (competitionId == null) {
            if (!role.getAssignableScope().allowsGlobal()) {
                throw ScopeException.onlyInCompetition(role.getName());
            }
            return new NewAssignment(role, null, null);
        }
        if (!role.getAssignableScope().allowsCompetition()) {
            throw ScopeException.onlyGlobal(role.getName());
        }
        String competitionName = competitionScope.findCompetitionName(competitionId)
            .orElseThrow(() -> EntityNotFoundException.competition(competitionId));
        if (competitionScope.isCompetitorIn(user.getId(), competitionId)) {
            throw ScopeException.competitorInCompetition(user.getUsername(), competitionName);
        }
        return new NewAssignment(role, competitionId, competitionName);
    }
}
