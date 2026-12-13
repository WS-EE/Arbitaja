package com.arbitaja.backend.scoring.core.domain.model;

import java.time.Instant;
import java.util.UUID;

/**
 * The check output behind a score (spec 0035): the score's own, or for a correction the output of the nearest row up
 * its chain that has some. It comes from competitors' machines: show it as plain text only (decisions/0006.*).
 *
 * @param scoreId        the score asked about
 * @param basedOnScoreId the row the output belongs to when it isn't {@code scoreId}, else null
 * @param stderrStored   false for agent scores recorded before spec 0035 whose run couldn't be recovered
 */
public record ScoreOutput(
    Integer scoreId,
    Integer basedOnScoreId,
    String stdout,
    String stderr,
    boolean stderrStored,
    UUID runId,
    Instant runStartedAt
) {
    public static ScoreOutput none(Integer scoreId) {
        return new ScoreOutput(scoreId, null, null, null, true, null, null);
    }
}
