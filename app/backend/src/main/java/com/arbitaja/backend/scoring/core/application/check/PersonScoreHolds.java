package com.arbitaja.backend.scoring.core.application.check;

import com.arbitaja.backend.scoring.core.port.out.check.ScoreHoldRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.check.ScoringCheckLookupPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Any score a person records holds a checked criterion (spec 0023, decisions/0026.*): a score sent with a
 * personal key, one added with the Add score form, a correction and Set points. So no person's score is
 * overwritten by the next agent round; a judge releases the hold to hand the criterion back.
 */
@Component
@RequiredArgsConstructor
public class PersonScoreHolds {

    private final ScoringCheckLookupPort checks;
    private final ScoreHoldRepositoryPort holds;

    public void holdIfChecked(@NonNull Integer competitionId, @NonNull Integer competitorId, @NonNull Integer criterionId,
                              Integer userId, @NonNull Instant at) {
        if (checks.existsForCriterion(competitionId, criterionId)) {
            holds.holdIfNotHeld(competitionId, competitorId, criterionId, userId, at);
        }
    }
}
