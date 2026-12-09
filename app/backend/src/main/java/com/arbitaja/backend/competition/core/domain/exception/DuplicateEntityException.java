package com.arbitaja.backend.competition.core.domain.exception;

import org.springframework.http.HttpStatus;

/**
 * Thrown when an entity uniqueness constraint is violated.
 */
public class DuplicateEntityException extends DomainException {

    public DuplicateEntityException(String message) {
        super(message, HttpStatus.CONFLICT);
    }

    public static DuplicateEntityException competitionByName(String name) {
        return new DuplicateEntityException("Competition with name already exists: " + name);
    }

    public static DuplicateEntityException competitorByAlias(String alias) {
        return new DuplicateEntityException("Competitor with alias already exists: " + alias);
    }

    /** Spec 0020: a user has this email, so the competitor is probably that user. */
    public static DuplicateEntityException emailBelongsToUser(String username) {
        return new DuplicateEntityException("This email belongs to user '" + username
            + "'. Link the competitor to that user, or use another email.");
    }

    public static DuplicateEntityException schoolByName(String name) {
        return new DuplicateEntityException("School with name already exists: " + name);
    }

    public static DuplicateEntityException competitorAlreadyInCompetition(Integer competitionId, Integer competitorId) {
        return new DuplicateEntityException(
            "Competitor " + competitorId + " is already assigned to competition " + competitionId
        );
    }
}

