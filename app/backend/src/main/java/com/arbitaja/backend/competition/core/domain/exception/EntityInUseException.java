package com.arbitaja.backend.competition.core.domain.exception;

import org.springframework.http.HttpStatus;

/**
 * Thrown when an entity cannot be removed because other data still depends on it.
 */
public class EntityInUseException extends DomainException {

    public EntityInUseException(String message) {
        super(message, HttpStatus.CONFLICT);
    }

    public static EntityInUseException competitorHasScores(Integer competitorId) {
        return new EntityInUseException(
            "Competitor " + competitorId + " has recorded scores and cannot be deleted"
        );
    }
}
