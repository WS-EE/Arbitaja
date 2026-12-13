package com.arbitaja.backend.competition.core.domain.exception;

import org.springframework.http.HttpStatus;

/**
 * A change the competition's state doesn't allow (spec 0024), answered with 409 and a message naming the
 * step to take first.
 */
public class StateConflictException extends DomainException {

    public StateConflictException(String message) {
        super(message, HttpStatus.CONFLICT);
    }

    public static StateConflictException archived(String competitionName) {
        return new StateConflictException(
            "Competition '" + competitionName + "' is archived. Unarchive it before changing it.");
    }

    public static StateConflictException alreadyArchived(String competitionName) {
        return new StateConflictException("Competition '" + competitionName + "' is already archived.");
    }

    public static StateConflictException notArchived(String competitionName) {
        return new StateConflictException("Competition '" + competitionName + "' is not archived.");
    }

    public static StateConflictException notEnded() {
        return new StateConflictException("The competition hasn't ended yet");
    }

    public static StateConflictException notPublished() {
        return new StateConflictException("Publish the scores before archiving");
    }

    public static StateConflictException scoresNotArchived(String competitionName) {
        return new StateConflictException(
            "Competition '" + competitionName + "' has recorded scores. Archive it first.");
    }
}
