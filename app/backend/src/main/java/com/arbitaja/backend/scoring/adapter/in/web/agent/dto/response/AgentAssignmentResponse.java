package com.arbitaja.backend.scoring.adapter.in.web.agent.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * What an agent runs (spec 0023, {@code docs/app/scoring-agents.md}). No competitor names or emails.
 * {@code revision} is also the ETag: send it back in {@code If-None-Match} to get 304 while nothing changed.
 */
public record AgentAssignmentResponse(
    @NotNull String revision,
    @NotNull @JsonProperty("server_time") Instant serverTime,
    @NotNull AssignmentCompetition competition,
    @NotNull AssignmentAgent agent,
    @NotNull List<AssignmentScript> scripts,
    @NotNull List<AssignmentCheck> checks
) {
    /** {@code scoring_open}: whether rounds run now (started, agent scoring not closed). */
    public record AssignmentCompetition(
        @NotNull Integer id,
        @JsonProperty("start_time") Instant startTime,
        @JsonProperty("end_time") Instant endTime,
        @JsonProperty("agent_scoring_closed_at") Instant agentScoringClosedAt,
        @NotNull @JsonProperty("scores_published") Boolean scoresPublished,
        @NotNull @JsonProperty("scoring_open") Boolean scoringOpen
    ) {
    }

    public record AssignmentAgent(
        @NotNull Integer id,
        @NotNull String name,
        @NotNull @JsonProperty("round_interval_seconds") Integer roundIntervalSeconds,
        @NotNull Integer concurrency
    ) {
    }

    public record AssignmentScript(
        @NotNull Integer id,
        @NotNull String name,
        @NotNull String interpreter,
        @NotNull String body,
        @NotNull String sha256
    ) {
    }

    public record AssignmentCheck(
        @NotNull Integer id,
        @NotNull @JsonProperty("criterion_id") Integer criterionId,
        @NotNull @JsonProperty("script_id") Integer scriptId,
        @JsonProperty("target_host") String targetHost,
        @NotNull String transport,
        @NotNull @JsonProperty("match_rule") String matchRule,
        @NotNull @JsonProperty("timeout_seconds") Integer timeoutSeconds,
        String args,
        @NotNull List<AssignmentTarget> targets
    ) {
    }

    /**
     * One competitor's filled-in values; {@code pattern} is the RE2 pattern for wildcard and regex. {@code address}
     * is null for a local check without a target host.
     */
    public record AssignmentTarget(
        @NotNull @JsonProperty("competitor_id") Integer competitorId,
        @NotNull Map<String, String> variables,
        String address,
        @JsonProperty("jump_address") String jumpAddress,
        @JsonProperty("expected_output") String expectedOutput,
        String pattern
    ) {
    }
}
