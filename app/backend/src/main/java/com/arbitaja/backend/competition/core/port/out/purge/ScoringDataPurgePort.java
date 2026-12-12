package com.arbitaja.backend.competition.core.port.out.purge;

import lombok.NonNull;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

/**
 * The scoring module's part of the purge (spec 0024), in the purge's transaction.
 */
public interface ScoringDataPurgePort {

    record PurgedScoring(long scores, List<Integer> criterionIds, List<Integer> agentUserIds) {
    }

    PurgedScoring purgeCompetition(@NonNull Integer competitionId);

    long purgeUnusedCriteria(@NonNull Collection<Integer> criterionIds);

    long purgeDeletedScoresBefore(@NonNull Instant cutoff);
}
