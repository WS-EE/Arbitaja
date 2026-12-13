package com.arbitaja.backend.scoring.core.domain.exception;

import org.springframework.http.HttpStatus;

/**
 * Thrown when access to scoring resources is denied.
 */
public class ForbiddenException extends DomainException {

    public ForbiddenException(String message) {
        super(message, HttpStatus.FORBIDDEN);
    }

    public static ForbiddenException keyLimitedToOtherCompetition(Integer competitionId) {
        return new ForbiddenException("This API key is limited to competition " + competitionId);
    }

    public static ForbiddenException cannotRecordIn(Integer competitionId) {
        return new ForbiddenException("Missing permission RECORD_SCORING_RESULTS in competition " + competitionId);
    }

    public static ForbiddenException scoresNotPublished() {
        return new ForbiddenException("Scores are not published yet");
    }

    public static ForbiddenException notAnAgent() {
        return new ForbiddenException("This key belongs to no scoring agent of its competition");
    }

    public static ForbiddenException agentDisabled(String name) {
        return new ForbiddenException("Scoring agent '" + name + "' is disabled");
    }

    public static ForbiddenException addressNotAllowed(String name, String address) {
        return new ForbiddenException("Scoring agent '" + name + "' doesn't accept calls from " + address);
    }
}
