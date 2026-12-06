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

    public static EntityInUseException competitionHasScores(String competitionName) {
        return new EntityInUseException(
            "Competition '" + competitionName + "' has recorded scores and cannot be deleted"
        );
    }

    public static EntityInUseException schoolInUse(String schoolName, long people) {
        return new EntityInUseException(
            "School '" + schoolName + "' is used by " + people + (people == 1 ? " person" : " people")
                + " (competitors, users or signups) and cannot be deleted. Move them to another school first."
        );
    }
}
