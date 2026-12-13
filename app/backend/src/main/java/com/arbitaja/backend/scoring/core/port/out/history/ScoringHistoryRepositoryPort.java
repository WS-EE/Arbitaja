package com.arbitaja.backend.scoring.core.port.out.history;

import com.arbitaja.backend.scoring.core.domain.model.ScoringHistoryEntry;
import lombok.NonNull;

import java.util.List;
import java.util.Optional;

/**
 * Output port for writing scoring history rows and reading single rows.
 */
public interface ScoringHistoryRepositoryPort {

    ScoringHistoryEntry save(@NonNull ScoringHistoryEntry entry);

    /**
     * Saves a correction row at once. Throws {@code StateConflictException.correctedMeanwhile()} when
     * the replaced row got another correction meanwhile (the unique {@code replaces_id}).
     */
    ScoringHistoryEntry saveCorrection(@NonNull ScoringHistoryEntry correction);

    /** A live (not deleted) row. */
    Optional<ScoringHistoryEntry> findById(@NonNull Integer id);

    /** Whether a correction replaced the row. */
    boolean isReplaced(@NonNull Integer id);

    /** The row that counts now for the competitor and criterion (latest, not replaced), if any. */
    Optional<ScoringHistoryEntry> findCurrent(@NonNull Integer competitionId, @NonNull Integer competitorId,
                                              @NonNull Integer criterionId);

    /** Every current score of the competition (replaced rows skipped), with {@code addedByUsername}. */
    List<ScoringHistoryEntry> findCurrentInCompetition(@NonNull Integer competitionId);
}
