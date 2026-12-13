package com.arbitaja.backend.scoring.core.port.out.history;

import com.arbitaja.backend.scoring.core.domain.model.HistoryFilter;
import com.arbitaja.backend.scoring.core.domain.model.HistoryFilterOptions;
import com.arbitaja.backend.scoring.core.domain.model.HistorySummary;
import com.arbitaja.backend.scoring.core.domain.model.ScoreChange;
import com.arbitaja.backend.scoring.core.domain.model.ScoreOutput;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCompetition;
import com.arbitaja.backend.scoring.core.domain.model.ScoringHistoryRow;
import lombok.NonNull;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.Optional;

/**
 * Read queries of the score history table and the Score changes view (spec 0024), newest first.
 */
public interface ScoringHistoryTableQueryPort {

    Page<ScoringHistoryRow> findRows(@NonNull ScoringCompetition competition, @NonNull HistoryFilter filter,
                                     @NonNull Pageable pageable);

    /**
     * Corrections, deletes and restores. {@code person} matches the username of whoever made the change,
     * case ignored.
     */
    Page<ScoreChange> findChanges(@NonNull Integer competitionId, Integer competitorId, Integer criterionId,
                                  String person, @NonNull Pageable pageable);

    /** What deleting by the filter would remove: rows that count, and their spread. */
    HistorySummary summarize(@NonNull Integer competitionId, @NonNull HistoryFilter filter);

    HistoryFilterOptions filterOptions(@NonNull Integer competitionId);

    /**
     * The check output behind a live or deleted score of the competition (spec 0035); empty when the competition has
     * no such score.
     */
    Optional<ScoreOutput> findOutput(@NonNull Integer competitionId, @NonNull Integer scoreId);
}
