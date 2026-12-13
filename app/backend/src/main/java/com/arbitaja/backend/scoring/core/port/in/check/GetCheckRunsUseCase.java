package com.arbitaja.backend.scoring.core.port.in.check;

import com.arbitaja.backend.scoring.core.domain.model.ScoreHold;
import com.arbitaja.backend.scoring.core.domain.model.ScoringHistoryEntry;
import com.arbitaja.backend.scoring.core.domain.model.check.CheckRun;
import com.arbitaja.backend.scoring.core.domain.model.check.ScoringAgent;
import lombok.NonNull;

import java.time.Instant;
import java.util.List;

/**
 * The Checks tab (spec 0023): each check's latest run per competitor, the open holds, what can't be filled,
 * and the agents' status.
 */
public interface GetCheckRunsUseCase {

    record Unfilled(Integer checkId, Integer competitorId, List<String> missingVariables) {
    }

    /** {@code scores}: the current scores (spec 0035), or null when the viewer may not see them. */
    record CheckRunsStatus(Instant agentScoringClosedAt, boolean agentScoresRecord, List<CheckRun> runs,
                           List<ScoreHold> holds, List<Unfilled> unfilled, List<ScoringAgent> agents,
                           List<ScoringHistoryEntry> scores) {
    }

    /** {@code withScores}: the viewer holds VIEW_SCORING_HISTORY in the competition. */
    CheckRunsStatus status(@NonNull Integer competitionId, boolean withScores);
}
