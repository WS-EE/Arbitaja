package com.arbitaja.backend.scoring.core.port.out.check;

import lombok.NonNull;

/**
 * Whether a criterion has a check in a competition (spec 0023).
 */
public interface ScoringCheckLookupPort {

    boolean existsForCriterion(@NonNull Integer competitionId, @NonNull Integer criterionId);
}
