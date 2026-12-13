package com.arbitaja.backend.scoring.core.domain.model;

import com.arbitaja.backend.scoring.core.domain.exception.StateConflictException;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;

/**
 * Slim competition projection used by scoring use cases, with the lifecycle rules of specs 0023
 * and 0024: running → ended → published → archived, plus agent scoring, which runs from the start
 * time until an organiser closes it.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(of = "id")
public class ScoringCompetition {

    private Integer id;
    private String name;
    private Timestamp startTime;
    private Timestamp endTime;
    private Timestamp scoreShowtime;
    private Boolean publishScores;
    /** Set while the competition is archived (spec 0024): it is read-only. */
    private Instant archivedAt;
    /** Set once someone closed agent scoring (spec 0023); null while it is open. */
    private Instant agentScoringClosedAt;

    /** Start to end time, both included: the window of {@code POST /v2/scoring/history} and the Add score form. */
    public boolean isActiveAt(Instant moment) {
        if (startTime == null || endTime == null) {
            return false;
        }
        Instant start = startTime.toInstant();
        Instant end = endTime.toInstant();
        return !moment.isBefore(start) && !moment.isAfter(end);
    }

    public boolean hasStartedAt(Instant moment) {
        return startTime != null && !moment.isBefore(startTime.toInstant());
    }

    public boolean hasEndedAt(Instant moment) {
        return endTime != null && moment.isAfter(endTime.toInstant());
    }

    /** A score time before the start or after the end (spec 0027). */
    public boolean isOutsideCompetitionTime(Instant scoreTime) {
        return scoreTime != null && !isActiveAt(scoreTime);
    }

    public boolean isScorePublished() {
        return Boolean.TRUE.equals(publishScores);
    }

    public boolean isArchived() {
        return archivedAt != null;
    }

    /** Anything about an archived competition (checks, agents, criteria links, scores): 409 (spec 0024). */
    public void assertNotArchived() {
        if (isArchived()) {
            throw StateConflictException.archived(name);
        }
    }

    /**
     * Correcting, deleting and restoring scores: allowed until the scores are published (spec 0024).
     * 409 with the step to take otherwise.
     */
    public void assertScoresCanChange() {
        assertNotArchived();
        if (isScorePublished()) {
            throw StateConflictException.scoresPublished(name);
        }
    }

    /** Agent scoring is open from the start time until someone closes it, also after the end time (spec 0023). */
    public boolean isAgentScoringOpenAt(Instant moment) {
        return hasStartedAt(moment) && agentScoringClosedAt == null;
    }

    /**
     * Agent outcomes, Set points and Release record scores only while agent scoring is open and the
     * scores aren't published (publishing stops agent scoring; archiving needs published scores).
     */
    public boolean agentScoresRecordAt(Instant moment) {
        return isAgentScoringOpenAt(moment) && !isScorePublished() && !isArchived();
    }

    /**
     * Why an agent's outcomes are refused now, if they are (spec 0023): archived, not started or closed. The
     * agent API answers with {@link AgentScoringRefusal#message()} ({@code docs/app/scoring-agents.md}); Set
     * points and Release throw the matching {@link StateConflictException} through {@link #assertAgentScoringOpen}.
     */
    public Optional<AgentScoringRefusal> agentScoringRefusal(Instant moment) {
        if (isArchived()) {
            return Optional.of(AgentScoringRefusal.ARCHIVED);
        }
        if (!hasStartedAt(moment)) {
            return Optional.of(AgentScoringRefusal.NOT_STARTED);
        }
        if (agentScoringClosedAt != null) {
            return Optional.of(AgentScoringRefusal.CLOSED);
        }
        return Optional.empty();
    }

    /** Setting points and releasing a hold: 409 unless agent scores record now. */
    public void assertAgentScoringOpen(Instant moment) {
        assertScoresCanChange();
        agentScoringRefusal(moment).ifPresent(refusal -> {
            throw switch (refusal) {
                case ARCHIVED -> StateConflictException.archived(name);
                case NOT_STARTED -> StateConflictException.notStarted(name);
                case CLOSED -> StateConflictException.agentScoringClosed(name);
            };
        });
    }

    public enum AgentScoringRefusal {
        ARCHIVED("The competition is archived"),
        NOT_STARTED("The competition hasn't started yet"),
        CLOSED("Agent scoring is closed");

        private final String message;

        AgentScoringRefusal(String message) {
            this.message = message;
        }

        public String message() {
            return message;
        }
    }
}
