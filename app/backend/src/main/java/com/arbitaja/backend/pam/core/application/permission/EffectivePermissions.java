package com.arbitaja.backend.pam.core.application.permission;

import com.arbitaja.backend.pam.core.port.out.competition.CompetitionScopePort;
import com.arbitaja.backend.pam.core.port.out.permission.PermissionRepositoryPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.Set;

import static com.arbitaja.backend.pam.core.domain.enums.PermissionCode.*;

/**
 * The permission keys a user holds in a scope (CheckAccess steps 2-5, spec 0005): the keys of
 * their global assignments, plus the scopable keys of their assignments in that competition,
 * minus what the conflict-of-interest rule denies there.
 */
@Component
@RequiredArgsConstructor
public class EffectivePermissions {

    /** Denied in a competition to anyone who competes in it, whatever their roles. */
    public static final Set<String> CONFLICT_OF_INTEREST_KEYS =
        Set.of(RECORD_SCORING_RESULTS.name(), VIEW_UNPUBLISHED_RESULTS.name(),
            // spec 0024: someone competing can't see or change their competition's history
            VIEW_SCORING_HISTORY.name(), EDIT_SCORING_HISTORY.name(), DELETE_SCORING_RESULTS.name(),
            // spec 0023: nor see or edit how they are checked, or run the agents
            VIEW_SCORING_CHECKS.name(), MANAGE_SCORING_CHECKS.name(), MANAGE_SCORING_AGENTS.name(),
            // spec 0030: nor open their competition's admin page
            ACCESS_COMPETITION_ADMIN.name());

    private final PermissionRepositoryPort permissionRepository;
    private final CompetitionScopePort competitionScope;

    /**
     * @param competitionId the competition, or {@code null} for the global scope
     */
    public Set<String> keysOf(@NonNull Integer userId, Integer competitionId) {
        return withoutConflicts(userId, competitionId, permissionRepository.findEffectivePermissionKeys(userId, competitionId));
    }

    /** The keys minus what the conflict-of-interest rule denies the user in the competition. */
    public Set<String> withoutConflicts(@NonNull Integer userId, Integer competitionId, Set<String> keys) {
        if (competitionId == null || !competitionScope.isCompetitorIn(userId, competitionId)) {
            return keys;
        }
        Set<String> allowed = new HashSet<>(keys);
        allowed.removeAll(CONFLICT_OF_INTEREST_KEYS);
        return allowed;
    }
}
