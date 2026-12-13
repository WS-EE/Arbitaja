package com.arbitaja.backend.scoring.core.application.history;

import com.arbitaja.backend.scoring.core.domain.exception.EntityNotFoundException;
import com.arbitaja.backend.scoring.core.domain.model.HistoryFilter;
import com.arbitaja.backend.scoring.core.domain.model.HistoryFilterOptions;
import com.arbitaja.backend.scoring.core.domain.model.HistorySummary;
import com.arbitaja.backend.scoring.core.domain.model.ScoreChange;
import com.arbitaja.backend.scoring.core.domain.model.ScoreOutput;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCompetition;
import com.arbitaja.backend.scoring.core.domain.model.ScoringHistoryRow;
import com.arbitaja.backend.scoring.core.port.in.history.GetScoringHistoryUseCase;
import com.arbitaja.backend.scoring.core.port.out.history.ScoringHistoryTableQueryPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads the score history of one competition (spec 0024). A deleted competition answers 404.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GetScoringHistoryService implements GetScoringHistoryUseCase {

    private final ScoreRecordingRules rules;
    private final ScoringHistoryTableQueryPort query;

    @Override
    public Page<ScoringHistoryRow> listHistory(@NonNull Integer competitionId, @NonNull HistoryFilter filter,
                                               @NonNull Pageable pageable) {
        ScoringCompetition competition = rules.competition(competitionId);
        // The rows of one delete or restore are deleted or replaced rows, or both.
        HistoryFilter effective = filter.batchId() == null ? filter
            : new HistoryFilter(filter.competitorId(), filter.criterionId(), filter.from(), filter.to(), true, true, filter.batchId());
        return query.findRows(competition, effective, pageable);
    }

    @Override
    public Page<ScoreChange> listChanges(@NonNull Integer competitionId, Integer competitorId, Integer criterionId,
                                         String person, @NonNull Pageable pageable) {
        rules.competition(competitionId);
        return query.findChanges(competitionId, competitorId, criterionId,
            person == null || person.isBlank() ? null : person.trim(), pageable);
    }

    @Override
    public HistorySummary summarize(@NonNull Integer competitionId, @NonNull HistoryFilter filter) {
        rules.competition(competitionId);
        return query.summarize(competitionId, filter.forDeleting());
    }

    @Override
    public HistoryFilterOptions filterOptions(@NonNull Integer competitionId) {
        rules.competition(competitionId);
        return query.filterOptions(competitionId);
    }

    @Override
    public ScoreOutput getOutput(@NonNull Integer competitionId, @NonNull Integer scoreId) {
        rules.competition(competitionId);
        return query.findOutput(competitionId, scoreId)
            .orElseThrow(() -> EntityNotFoundException.score(competitionId, scoreId));
    }
}
