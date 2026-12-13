package com.arbitaja.backend.scoring.core.port.in.check;

import com.arbitaja.backend.scoring.core.domain.model.ScoreHold;
import com.arbitaja.backend.scoring.core.domain.model.ScoringHistoryEntry;
import lombok.NonNull;

/**
 * A judge's points for a checked criterion (spec 0023, decisions/0026.*): Set points records them and holds the
 * criterion, so the agent's outcomes there record nothing; Release to agent ends the hold.
 */
public interface HoldScoreUseCase {

    record HeldScore(ScoreHold hold, ScoringHistoryEntry entry) {
    }

    HeldScore setPoints(@NonNull Integer competitionId, @NonNull Integer competitorId, @NonNull Integer criterionId,
                        @NonNull Double points, @NonNull String username);

    /** Ends the hold; returns the score the latest run recorded at once, or null when nothing changed. */
    ScoringHistoryEntry release(@NonNull Integer competitionId, @NonNull Integer competitorId, @NonNull Integer criterionId,
                                @NonNull String username);
}
