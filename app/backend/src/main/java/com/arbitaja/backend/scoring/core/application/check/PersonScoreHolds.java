package com.arbitaja.backend.scoring.core.application.check;

import com.arbitaja.backend.scoring.core.application.history.ScoringAuditDetails;
import com.arbitaja.backend.scoring.core.domain.enums.ScoringAuditAction;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCompetition;
import com.arbitaja.backend.scoring.core.domain.model.ScoringHistoryEntry;
import com.arbitaja.backend.scoring.core.port.out.audit.ScoringAuditPort;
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
    private final ScoringAuditPort audit;

    public void holdIfChecked(@NonNull ScoringCompetition competition, @NonNull ScoringHistoryEntry score,
                              @NonNull Instant at) {
        Integer competitionId = competition.getId();
        Integer criterionId = score.getScoringCriterionId();
        Integer competitorId = score.getCompetitorId();
        if (checks.existsForCriterion(competitionId, criterionId)
            && holds.holdIfNotHeld(competitionId, competitorId, criterionId, score.getAddedByUserId(), at)) {
            var details = ScoringAuditDetails.ofScore(competition, competitorId, criterionId, score.getScoringCriterionName());
            details.put("score_id", score.getId());
            details.put("points", score.getPointsGiven());
            audit.record(ScoringAuditAction.SCORE_HELD, competitionId, details);
        }
    }
}
