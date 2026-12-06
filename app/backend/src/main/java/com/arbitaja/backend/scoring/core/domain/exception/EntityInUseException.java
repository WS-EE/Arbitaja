package com.arbitaja.backend.scoring.core.domain.exception;

import org.springframework.http.HttpStatus;

/**
 * Thrown when an entity cannot be removed because other data still depends on it.
 */
public class EntityInUseException extends DomainException {

    public EntityInUseException(String message) {
        super(message, HttpStatus.CONFLICT);
    }

    public static EntityInUseException criterionHasScores(String criterionName) {
        return new EntityInUseException(
            "Scoring criterion '" + criterionName + "' has recorded scores and cannot be deleted"
        );
    }
}
