package com.arbitaja.backend.scoring.core.port.out.purge;

import lombok.NonNull;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

/**
 * Removes scoring rows for good (spec 0024 purge). Each method is one set of statements in the caller's
 * transaction.
 */
public interface ScoringPurgeRepositoryPort {

    List<Integer> findLinkedCriterionIds(@NonNull Integer competitionId);

    List<Integer> findAgentUserIds(@NonNull Integer competitionId);

    /** Deletes everything the competition holds in scoring; returns the number of live score rows removed. */
    long deleteCompetitionData(@NonNull Integer competitionId);

    long deleteUnusedCriteria(@NonNull Collection<Integer> criterionIds);

    long deleteDeletedScoresBefore(@NonNull Instant cutoff);
}
