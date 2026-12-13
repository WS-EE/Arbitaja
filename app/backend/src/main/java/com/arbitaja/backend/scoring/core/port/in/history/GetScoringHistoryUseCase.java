package com.arbitaja.backend.scoring.core.port.in.history;

import com.arbitaja.backend.scoring.core.domain.model.HistoryFilter;
import com.arbitaja.backend.scoring.core.domain.model.HistoryFilterOptions;
import com.arbitaja.backend.scoring.core.domain.model.HistorySummary;
import com.arbitaja.backend.scoring.core.domain.model.ScoreChange;
import com.arbitaja.backend.scoring.core.domain.model.ScoreOutput;
import com.arbitaja.backend.scoring.core.domain.model.ScoringHistoryRow;
import lombok.NonNull;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/**
 * Input port for the score history table, its filters and summary, and the Score changes view (spec 0024).
 */
public interface GetScoringHistoryUseCase {

    Page<ScoringHistoryRow> listHistory(@NonNull Integer competitionId, @NonNull HistoryFilter filter, @NonNull Pageable pageable);

    Page<ScoreChange> listChanges(@NonNull Integer competitionId, Integer competitorId, Integer criterionId, String person,
                                  @NonNull Pageable pageable);

    HistorySummary summarize(@NonNull Integer competitionId, @NonNull HistoryFilter filter);

    HistoryFilterOptions filterOptions(@NonNull Integer competitionId);

    /** The check output behind a live or deleted score (spec 0035); 404 when the competition has no such score. */
    ScoreOutput getOutput(@NonNull Integer competitionId, @NonNull Integer scoreId);
}
