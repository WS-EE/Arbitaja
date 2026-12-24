package com.arbitaja.backend.scoring.core.port.out.check;

import com.arbitaja.backend.scoring.core.domain.model.check.CheckScript;
import com.arbitaja.backend.scoring.core.domain.model.check.CompetitorVariables;
import com.arbitaja.backend.scoring.core.domain.model.check.ScoringAgent;
import com.arbitaja.backend.scoring.core.domain.model.check.ScoringCheck;
import com.arbitaja.backend.scoring.core.domain.model.check.TargetHost;
import lombok.NonNull;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * A competition's agents, target hosts, scripts, checks and competitor variables (spec 0023). Finders that
 * take a competition id answer only rows of that competition, so an id from another one is not found.
 */
public interface CheckSetupRepositoryPort {

    // Agents

    List<ScoringAgent> findAgents(@NonNull Integer competitionId);

    Optional<ScoringAgent> findAgent(@NonNull Integer competitionId, @NonNull Integer agentId);

    Optional<ScoringAgent> findAgentByUser(@NonNull Integer userId);

    ScoringAgent saveAgent(@NonNull ScoringAgent agent);

    void deleteAgent(@NonNull Integer agentId);

    /** Makes the agent the competition's only default agent (spec 0030). */
    void setDefaultAgent(@NonNull Integer competitionId, @NonNull Integer agentId);

    void touchAgent(@NonNull Integer agentId, @NonNull Instant seenAt, String agentVersion);

    /** Whether the agent's account recorded any score (live or deleted rows). */
    boolean agentRecordedScores(@NonNull ScoringAgent agent);

    long countChecksOfAgent(@NonNull Integer agentId);

    // Target hosts

    List<TargetHost> findHosts(@NonNull Integer competitionId);

    Optional<TargetHost> findHost(@NonNull Integer competitionId, @NonNull Integer hostId);

    TargetHost saveHost(@NonNull TargetHost host);

    void deleteHost(@NonNull Integer hostId);

    long countChecksOfHost(@NonNull Integer hostId);

    boolean hostHasScores(@NonNull Integer hostId);

    // Scripts

    List<CheckScript> findScripts(@NonNull Integer competitionId);

    Optional<CheckScript> findScript(@NonNull Integer competitionId, @NonNull Integer scriptId);

    CheckScript saveScript(@NonNull CheckScript script);

    void deleteScript(@NonNull Integer scriptId);

    long countChecksOfScript(@NonNull Integer scriptId);

    // Checks

    /** Only the check and criterion ids needed to take a batch's score locks. */
    Map<Integer, Integer> findCheckCriteria(@NonNull Integer competitionId);

    List<ScoringCheck> findChecks(@NonNull Integer competitionId);

    Optional<ScoringCheck> findCheck(@NonNull Integer competitionId, @NonNull Integer checkId);

    Optional<ScoringCheck> findCheckOfCriterion(@NonNull Integer competitionId, @NonNull Integer criterionId);

    ScoringCheck saveCheck(@NonNull ScoringCheck check);

    /** Deletes the check with its runs; the caller has checked that no score refers to it. */
    void deleteCheck(@NonNull Integer checkId);

    boolean checkHasScores(@NonNull Integer checkId);

    boolean competitionHasChecks(@NonNull Integer competitionId);

    // Competitor variables

    /** Every competitor enrolled in the competition, with their variables there (empty when none). */
    List<CompetitorVariables> findVariables(@NonNull Integer competitionId);

    void saveVariables(@NonNull Integer competitionId, @NonNull Integer competitorId, @NonNull Map<String, String> values);

    /** The competitor's own agent in the competition (spec 0023), if they have one. */
    Optional<Integer> findCompetitorAgentId(@NonNull Integer competitionId, @NonNull Integer competitorId);

    /** Every competitor in the competition with its own agent (null: the default agent), in one query. */
    List<Membership> findMemberships(@NonNull Integer competitionId);

    record Membership(Integer competitorId, Integer agentId) {
    }

    /** Sets or clears (null) the competitor's own agent. */
    void saveCompetitorAgent(@NonNull Integer competitionId, @NonNull Integer competitorId, Integer agentId);

    /** The competitors whose default agent this is. */
    List<Integer> findCompetitorsOfAgent(@NonNull Integer agentId);

    /** How many competitors have this agent as their own. */
    long countCompetitorsOfAgent(@NonNull Integer agentId);

    // Agent scoring

    /** Closes agent scoring ({@code at} and {@code userId} set) or reopens it ({@code at} null). */
    void setAgentScoringClosed(@NonNull Integer competitionId, Instant at, Integer userId);
}
