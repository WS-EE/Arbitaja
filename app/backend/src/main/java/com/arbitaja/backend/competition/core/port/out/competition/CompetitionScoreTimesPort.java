package com.arbitaja.backend.competition.core.port.out.competition;

import com.arbitaja.backend.competition.core.domain.model.ScoresOutsideTimes;
import lombok.NonNull;

import java.time.Instant;

/**
 * Reads the times of a competition's recorded scores (spec 0027). Only current scores count: a corrected
 * score counts once, through its correction, and deleted scores don't count.
 */
public interface CompetitionScoreTimesPort {

    ScoresOutsideTimes findScoresOutside(@NonNull Integer competitionId, @NonNull Instant start, @NonNull Instant end);
}
