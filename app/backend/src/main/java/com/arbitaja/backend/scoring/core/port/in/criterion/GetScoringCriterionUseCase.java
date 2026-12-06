package com.arbitaja.backend.scoring.core.port.in.criterion;

import com.arbitaja.backend.scoring.core.domain.model.ScoringCriterion;
import lombok.NonNull;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;

/**
 * Input port for querying scoring criteria.
 */
public interface GetScoringCriterionUseCase {

    List<ScoringCriterion> getAllScoringCriteria();

    ScoringCriterion getScoringCriterionById(@NonNull Integer id);

    List<ScoringCriterion> getScoringCriteriaForCompetition(@NonNull Integer competitionId);

    Page<ScoringCriterion> getScoringCriteriaPaged(String search, Pageable pageable);
}
