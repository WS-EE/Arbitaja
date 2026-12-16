package com.arbitaja.backend.scoring.core.domain.exception;

import org.springframework.http.HttpStatus;

/**
 * A change the competition's state doesn't allow (specs 0023 and 0024): 409 with a message naming
 * the step to take.
 */
public class StateConflictException extends DomainException {

    public StateConflictException(String message) {
        super(message, HttpStatus.CONFLICT);
    }

    public static StateConflictException scoresPublished(String competitionName) {
        return new StateConflictException("Scores of competition '" + competitionName
            + "' are published. Turn off Publish Scores before changing scores.");
    }

    public static StateConflictException archived(String competitionName) {
        return new StateConflictException("Competition '" + competitionName
            + "' is archived. Unarchive it before changing it.");
    }

    public static StateConflictException correctedMeanwhile() {
        return new StateConflictException("This score was corrected meanwhile. Reload and try again.");
    }

    public static StateConflictException replacedRow() {
        return new StateConflictException(
            "This score was replaced by a correction. Change the current row of its chain instead.");
    }

    public static StateConflictException countChanged(long expected, long actual) {
        return new StateConflictException("The filter now matches " + actual + " scores, not " + expected
            + ". Reload the summary and try again.");
    }

    public static StateConflictException notStarted(String competitionName) {
        return new StateConflictException("Competition '" + competitionName + "' hasn't started yet.");
    }

    public static StateConflictException agentScoringClosed(String competitionName) {
        return new StateConflictException("Agent scoring of competition '" + competitionName
            + "' is closed. Reopen it before changing checked scores.");
    }

    public static StateConflictException agentScoringAlreadyClosed(String competitionName) {
        return new StateConflictException("Agent scoring of competition '" + competitionName + "' is already closed.");
    }

    public static StateConflictException agentScoringNotClosed(String competitionName) {
        return new StateConflictException("Agent scoring of competition '" + competitionName + "' isn't closed.");
    }

    public static StateConflictException closeBeforeEnd(String competitionName) {
        return new StateConflictException("Agent scoring of competition '" + competitionName
            + "' can be closed at its end time or later.");
    }

    /** Spec 0035: Set points was sent for a run that is no longer the latest. */
    public static StateConflictException newerRun() {
        return new StateConflictException("A newer run arrived for this check. Look at its output and set the points again.");
    }

    /** Spec 0042: what the built-in agent doesn't allow; it manages its key itself and is always there. */
    public static StateConflictException builtinAgent(String refused) {
        return new StateConflictException("The Server Built-in Agent " + refused + ".");
    }

    /** Spec 0042: the built-in agent's account is agent-<competition id>-builtin. */
    public static StateConflictException reservedAgentName(String name) {
        return new StateConflictException("'" + name + "' is reserved for the Server Built-in Agent. Choose another name.");
    }
}
