package com.arbitaja.backend.scoring.core.domain.exception;

import org.springframework.http.HttpStatus;

/**
 * Thrown when an expected scoring-related entity is not found.
 */
public class EntityNotFoundException extends DomainException {

    public EntityNotFoundException(String message) {
        super(message, HttpStatus.NOT_FOUND);
    }

    /** Spec 0042: BUILTIN_AGENT_ENABLED is off, or the competition has no built-in agent (archived, deleted). */
    public static EntityNotFoundException builtinAgentOff() {
        return new EntityNotFoundException("The Server Built-in Agent isn't turned on on this server.");
    }

    public static EntityNotFoundException builtinAgentOf(Integer competitionId) {
        return new EntityNotFoundException("Competition " + competitionId + " has no Server Built-in Agent.");
    }

    public static EntityNotFoundException competition(Integer id) {
        return new EntityNotFoundException("Competition not found with id: " + id);
    }

    public static EntityNotFoundException competitor(Integer id) {
        return new EntityNotFoundException("Competitor not found with id: " + id);
    }

    public static EntityNotFoundException scoringCriterion(Integer id) {
        return new EntityNotFoundException("Scoring criterion not found with id: " + id);
    }

    public static EntityNotFoundException criterionNotInCompetition(Integer competitionId, Integer criterionId) {
        return new EntityNotFoundException(
            "Scoring criterion " + criterionId + " is not part of competition " + competitionId
        );
    }

    public static EntityNotFoundException competitorInCompetition(Integer competitionId, Integer competitorId) {
        return new EntityNotFoundException(
            "Competitor " + competitorId + " is not assigned to competition " + competitionId
        );
    }

    public static EntityNotFoundException score(Integer competitionId, Integer scoreId) {
        return new EntityNotFoundException("Score " + scoreId + " not found in competition " + competitionId);
    }

    public static EntityNotFoundException deletedScore(Integer competitionId, Integer scoreId) {
        return new EntityNotFoundException("Deleted score " + scoreId + " not found in competition " + competitionId);
    }

    public static EntityNotFoundException agent(Integer competitionId, Integer agentId) {
        return new EntityNotFoundException("Scoring agent " + agentId + " not found in competition " + competitionId);
    }

    public static EntityNotFoundException targetHost(Integer competitionId, Integer hostId) {
        return new EntityNotFoundException("Target host " + hostId + " not found in competition " + competitionId);
    }

    public static EntityNotFoundException script(Integer competitionId, Integer scriptId) {
        return new EntityNotFoundException("Script " + scriptId + " not found in competition " + competitionId);
    }

    public static EntityNotFoundException check(Integer competitionId, Integer checkId) {
        return new EntityNotFoundException("Check " + checkId + " not found in competition " + competitionId);
    }

    public static EntityNotFoundException noCheck(Integer competitionId, Integer criterionId) {
        return new EntityNotFoundException(
            "Scoring criterion " + criterionId + " has no check in competition " + competitionId);
    }

    public static EntityNotFoundException noHold(Integer competitorId, Integer criterionId) {
        return new EntityNotFoundException(
            "No judge holds the score of competitor " + competitorId + " for criterion " + criterionId);
    }
}
