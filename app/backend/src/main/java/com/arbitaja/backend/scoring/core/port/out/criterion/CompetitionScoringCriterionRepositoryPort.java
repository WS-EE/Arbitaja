package com.arbitaja.backend.scoring.core.port.out.criterion;

import com.arbitaja.backend.scoring.core.domain.model.ScoringCriterion;
import lombok.NonNull;

import java.util.List;

/**
 * Output port for persistence of competition-criterion links.
 */
public interface CompetitionScoringCriterionRepositoryPort {

    List<ScoringCriterion> findCriteriaForCompetition(@NonNull Integer competitionId);

    void linkCriterionToCompetition(@NonNull Integer competitionId, @NonNull Integer criterionId);

    void unlinkCriterionFromCompetition(@NonNull Integer competitionId, @NonNull Integer criterionId);

    /** Whether the criterion is part of the competition (a {@code competition_scoring_criteria} row). */
    boolean isLinked(@NonNull Integer competitionId, @NonNull Integer criterionId);
}
