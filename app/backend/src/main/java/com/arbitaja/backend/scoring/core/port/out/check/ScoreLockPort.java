package com.arbitaja.backend.scoring.core.port.out.check;

import lombok.NonNull;

import java.util.Collection;

/**
 * Serializes the scores of one competitor and criterion (spec 0040): a person's score, which opens a hold,
 * and an agent batch, which reads the holds, never interleave. The locks last until the transaction ends.
 */
public interface ScoreLockPort {

    /** One competitor and criterion in a competition. */
    record ScoreKey(@NonNull Integer competitorId, @NonNull Integer criterionId) {
    }

    /** Wait for all scores on this criterion before checking its maximum and changing it (decision 0043). */
    void lockCriterionForUpdate(@NonNull Integer criterionId);

    /** Waits for and takes the lock of one competitor and criterion: a person's score. */
    void lock(@NonNull Integer competitionId, @NonNull Integer competitorId, @NonNull Integer criterionId);

    /** Waits for and takes the locks of all these, in a fixed order and in one statement: an agent batch. */
    void lockAll(@NonNull Integer competitionId, @NonNull Collection<ScoreKey> scores);
}
