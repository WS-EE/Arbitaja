package com.arbitaja.backend.scoring.core.domain.exception;

import org.springframework.http.HttpStatus;

/**
 * Thrown when an entity cannot be removed because other data still depends on it.
 */
public class EntityInUseException extends DomainException {

    public EntityInUseException(String message) {
        super(message, HttpStatus.CONFLICT);
    }

    public static EntityInUseException totalBelowRecordedScore(String criterionName, Double total, double points,
                                                               String competitionName) {
        return new EntityInUseException(
            "Scoring criterion '" + criterionName + "' can't have total points " + total + ": a competitor in '"
                + competitionName + "' already has " + points + " for it"
        );
    }

    /** Spec 0024: a deleted competition keeps its criteria until the purge. */
    public static EntityInUseException criterionInDeletedCompetition(String criterionName, String competitionName,
                                                                     String purgeDay) {
        return new EntityInUseException("Scoring criterion '" + criterionName + "' is used by the deleted competition '"
            + competitionName + "' and cannot be changed this way until it is purged on " + purgeDay + ".");
    }

    public static EntityInUseException criterionHasScores(String criterionName) {
        return new EntityInUseException(
            "Scoring criterion '" + criterionName + "' has recorded scores and cannot be deleted"
        );
    }

    public static EntityInUseException criterionHasChecks(String criterionName, long checks) {
        return new EntityInUseException("Scoring criterion '" + criterionName + "' is tested by " + checks
            + " scoring check(s). Delete them in the competitions' check setup first.");
    }

    public static EntityInUseException manualWithChecks(String criterionName) {
        return new EntityInUseException("Scoring criterion '" + criterionName + "' is tested by a scoring check, "
            + "so it can't be manual. Delete the check first.");
    }

    public static EntityInUseException targetHostInUse(String name, long checks) {
        return new EntityInUseException("Target host '" + name + "' is used by " + checks
            + " check(s). Change or delete them first.");
    }

    public static EntityInUseException targetHostHasScores(String name) {
        return new EntityInUseException("Target host '" + name + "' cannot be deleted because recorded scores refer to it");
    }

    public static EntityInUseException scriptInUse(String name, long checks) {
        return new EntityInUseException("Script '" + name + "' is used by " + checks
            + " check(s). Change or delete them first.");
    }

    public static EntityInUseException checkHasScores(String criterionName) {
        return new EntityInUseException("The check of criterion '" + criterionName
            + "' recorded scores and cannot be deleted. Change it instead.");
    }

    public static EntityInUseException agentHasCompetitors(String name, long competitors) {
        return new EntityInUseException("Scoring agent '" + name + "' is the default agent of " + competitors
            + " competitor(s). Give them another agent first.");
    }

    public static EntityInUseException defaultAgent(String name) {
        return new EntityInUseException("Scoring agent '" + name + "' is the competition's default agent. "
            + "Make another agent the default first.");
    }

    public static EntityInUseException agentHasChecks(String name, long checks) {
        return new EntityInUseException("Scoring agent '" + name + "' runs " + checks
            + " check(s). Give them another agent or delete them first.");
    }

    public static EntityInUseException agentRecordedScores(String name) {
        return new EntityInUseException("Scoring agent '" + name
            + "' recorded scores and cannot be deleted. Disable it instead.");
    }
}
