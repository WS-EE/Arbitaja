package com.arbitaja.backend.pam.core.port.out.competition;

import lombok.NonNull;

import java.util.Optional;
import java.util.Set;

/**
 * What PAM needs to know about competitions for competition-scoped access (spec 0005 phase 4):
 * whether one exists, its name, and where a user competes (the conflict-of-interest rule).
 */
public interface CompetitionScopePort {

    Optional<String> findCompetitionName(@NonNull Integer competitionId);

    /** Whether the user's personal data belongs to a competitor in the competition. */
    boolean isCompetitorIn(@NonNull Integer userId, @NonNull Integer competitionId);

    /** The competitions the user's personal data competes in. */
    Set<Integer> competitionsWhereCompetitor(@NonNull Integer userId);
}
