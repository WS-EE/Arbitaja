package com.arbitaja.backend.scoring.core.domain.model.check;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * What one agent runs (spec 0023). {@code revision} changes whenever anything but the server time changes,
 * so an agent that sends its revision gets 304 while nothing changed.
 *
 * @param scoringOpen whether rounds run now: started, agent scoring not closed, scores not published
 */
public record AgentAssignment(
    String revision,
    Instant serverTime,
    Competition competition,
    Agent agent,
    List<Script> scripts,
    List<Check> checks
) {

    public record Competition(Integer id, Instant startTime, Instant endTime, Instant agentScoringClosedAt,
                              boolean scoresPublished, boolean scoringOpen) {
    }

    public record Agent(Integer id, String name, int roundIntervalSeconds, int concurrency) {
    }

    public record Script(Integer id, String name, String interpreter, String body, String sha256) {
    }

    /** {@code pattern} is the RE2 pattern for {@code wildcard} and {@code regex}, built by Arbitaja. */
    public record Target(Integer competitorId, Map<String, String> variables, String targetAddress, String jumpAddress,
                         String expectedOutput, String pattern) {
    }

    public record Check(Integer id, Integer criterionId, Integer scriptId, String targetHostName, String transport,
                        String matchRule, int timeoutSeconds, String args, List<Target> targets) {
    }
}
