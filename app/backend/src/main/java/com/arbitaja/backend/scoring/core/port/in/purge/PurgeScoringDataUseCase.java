package com.arbitaja.backend.scoring.core.port.in.purge;

import lombok.NonNull;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

/**
 * The scoring module's part of the daily purge (spec 0024), called by the competition module's purge job in
 * order: first each deleted competition's scoring data, then the criteria nothing uses any more, then
 * deleted score rows past the retention. Deleting a competition without scores calls
 * {@link #purgeCompetition} too (spec 0041). Runs in the caller's transaction.
 */
public interface PurgeScoringDataUseCase {

    /** What a deleted competition left behind in scoring. */
    record PurgedCompetition(long scores, List<Integer> criterionIds, List<Integer> agentUserIds) {
    }

    /**
     * Removes the competition's scores (live and deleted), change log, agents, checks, runs, holds, scripts,
     * target hosts and criterion links.
     */
    PurgedCompetition purgeCompetition(@NonNull Integer competitionId);

    /** Removes the given criteria that no competition links and nothing else refers to; returns how many went. */
    long purgeUnusedCriteria(@NonNull Collection<Integer> criterionIds);

    /** Removes deleted score rows deleted before the cutoff; returns how many went. */
    long purgeDeletedScoresBefore(@NonNull Instant cutoff);
}
