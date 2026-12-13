package com.arbitaja.backend.competition.core.domain.model;

import java.time.Instant;

/**
 * Current scores of a competition recorded outside a start … end window (spec 0027): how many before the
 * start, with the earliest of them, and how many after the end, with the latest. A score at the start or
 * end time itself is inside, as in scoring's {@code ScoringCompetition.isActiveAt}.
 */
public record ScoresOutsideTimes(long beforeStart, Instant firstBeforeStart, long afterEnd, Instant lastAfterEnd) {

    public static final ScoresOutsideTimes NONE = new ScoresOutsideTimes(0, null, 0, null);

    public boolean any() {
        return beforeStart > 0 || afterEnd > 0;
    }
}
