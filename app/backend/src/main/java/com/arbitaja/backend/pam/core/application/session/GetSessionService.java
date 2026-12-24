package com.arbitaja.backend.pam.core.application.session;

import com.arbitaja.backend.pam.core.application.permission.SessionPermissions;
import com.arbitaja.backend.pam.core.application.sod.SeparationOfDuties;
import com.arbitaja.backend.pam.core.domain.exception.SodException;
import com.arbitaja.backend.pam.core.domain.model.RoleRef;
import com.arbitaja.backend.pam.core.port.out.session.SessionRolesPort;
import java.util.HashSet;
import java.util.LinkedHashMap;
import com.arbitaja.backend.pam.core.domain.exception.EntityNotFoundException;
import com.arbitaja.backend.pam.core.domain.model.AccessSession;
import com.arbitaja.backend.pam.core.domain.model.RoleAssignment;
import com.arbitaja.backend.pam.core.port.in.session.GetSessionUseCase;
import com.arbitaja.backend.pam.core.port.out.competition.CompetitionScopePort;
import com.arbitaja.backend.pam.core.port.out.role.UserRoleRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.user.UserRepositoryPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GetSessionService implements GetSessionUseCase {

    private final UserRepositoryPort userRepository;
    private final UserRoleRepositoryPort userRoleRepository;
    private final CompetitionScopePort competitionScope;
    private final SessionPermissions sessionPermissions;
    private final SeparationOfDuties separationOfDuties;
    private final SessionRolesPort sessionRoles;

    @Override
    public AccessSession currentSession(@NonNull String username) {
        Integer userId = userRepository.findIdByUsername(username)
            .orElseThrow(() -> new EntityNotFoundException("User not found with username: " + username));
        List<RoleAssignment> assignments = userRoleRepository.findByUserId(userId);
        var keysByCompetition = sessionPermissions.keysByCompetition(userId);
        Set<String> global = new TreeSet<>(keysByCompetition.apply(null));

        // Only competitions where the answer can differ from the global one.
        Set<Integer> competitions = new TreeSet<>(competitionScope.competitionsWhereCompetitor(userId));
        assignments.stream().map(RoleAssignment::competitionId).filter(id -> id != null).forEach(competitions::add);
        Map<Integer, Set<String>> perCompetition = new TreeMap<>();
        for (Integer competitionId : competitions) {
            perCompetition.put(competitionId, new TreeSet<>(keysByCompetition.apply(competitionId)));
        }
        // Switchable roles: the user's roles from dynamic sets, and which of them are on.
        Set<Integer> dynamic = separationOfDuties.dynamicRoleIds();
        Map<Integer, RoleRef> switchable = new LinkedHashMap<>();
        assignments.stream().filter(a -> dynamic.contains(a.roleId()))
            .forEach(a -> switchable.putIfAbsent(a.roleId(), new RoleRef(a.roleId(), a.roleName())));
        Set<Integer> active = new TreeSet<>(sessionRoles.chosenDynamicRoleIds());
        active.retainAll(switchable.keySet());
        return new AccessSession(userId, username, assignments, global, perCompetition,
            List.copyOf(switchable.values()), active);
    }

    @Override
    @Transactional
    public AccessSession setActiveRoles(@NonNull String username, @NonNull List<Integer> roleIds) {
        Integer userId = userRepository.findIdByUsername(username)
            .orElseThrow(() -> new EntityNotFoundException("User not found with username: " + username));
        Set<Integer> dynamic = separationOfDuties.dynamicRoleIds();
        List<RoleAssignment> assignments = userRoleRepository.findByUserId(userId);
        Set<Integer> wanted = new HashSet<>(roleIds);
        for (Integer roleId : wanted) {
            String name = assignments.stream().filter(a -> a.roleId().equals(roleId)).map(RoleAssignment::roleName)
                .findFirst().orElseThrow(() -> SodException.notAssigned("#" + roleId));
            if (!dynamic.contains(roleId)) {
                throw SodException.notInDynamicSet(name);
            }
        }
        separationOfDuties.assertDynamicSetsHold(userId, wanted);
        sessionRoles.setChosenDynamicRoleIds(wanted);
        return currentSession(username);
    }
}
