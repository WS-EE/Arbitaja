package com.arbitaja.backend.competition.core.domain.exception;

import com.arbitaja.backend.competition.core.domain.model.PurgeDates;
import org.springframework.http.HttpStatus;

import java.time.Instant;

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

    /** Spec 0024: a deleted competition keeps its competitors until the purge. */
    public static EntityInUseException competitorInDeletedCompetition(Integer competitorId, String competitionName,
                                                                      Instant purgeDate) {
        return new EntityInUseException("Competitor " + competitorId + " is in the deleted competition '" + competitionName
            + "' and cannot be deleted until it is purged on " + PurgeDates.format(purgeDate) + ".");
    }

    public static EntityInUseException competitionHasRoleAssignments(String competitionName, long assignments) {
        return new EntityInUseException("Competition '" + competitionName + "' has " + assignments
            + " role assignments (such as judges or organisers). Remove them on the users' pages before deleting the competition.");
    }

    public static EntityInUseException competitionHasActiveApiKeys(String competitionName, long keys) {
        return new EntityInUseException("Competition '" + competitionName + "' has " + keys
            + " active API keys limited to it. Revoke them before deleting the competition.");
    }

    public static EntityInUseException schoolInUse(String schoolName, long people) {
        return new EntityInUseException(
            "School '" + schoolName + "' is used by " + people + (people == 1 ? " person" : " people")
                + " (competitors, users or signups) and cannot be deleted. Move them to another school first."
        );
    }
}
