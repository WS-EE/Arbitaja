package com.arbitaja.backend.scoring.adapter.in.web.check.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.List;

/**
 * The Checks tab (spec 0023). Run output comes from competitors' machines: show it as plain text only
 * (decisions/0006.*).
 */
public record CheckRunsResponse(
    @JsonProperty("agent_scoring_closed_at") Instant agentScoringClosedAt,
    /** Whether agent outcomes record scores now: agent scoring open and the scores not published. */
    @NotNull @JsonProperty("agent_scores_record") Boolean agentScoresRecord,
    @NotNull List<CheckRunEntry> runs,
    @NotNull List<ScoreHoldEntry> holds,
    @NotNull List<UnfilledTarget> unfilled,
    @NotNull List<AgentStatus> agents
) {
    public record CheckRunEntry(
        @NotNull @JsonProperty("check_id") Integer checkId,
        @NotNull @JsonProperty("criterion_id") Integer criterionId,
        @NotNull @JsonProperty("competitor_id") Integer competitorId,
        @JsonProperty("agent_id") Integer agentId,
        @NotNull String outcome,
        Double points,
        String stdout,
        String stderr,
        @JsonProperty("started_at") Instant startedAt,
        @JsonProperty("received_at") Instant receivedAt,
        @JsonProperty("duration_ms") Integer durationMs
    ) {
    }

    public record ScoreHoldEntry(
        @NotNull @JsonProperty("competitor_id") Integer competitorId,
        @NotNull @JsonProperty("criterion_id") Integer criterionId,
        @JsonProperty("held_by") String heldBy,
        @NotNull @JsonProperty("held_at") Instant heldAt
    ) {
    }

    public record UnfilledTarget(
        @NotNull @JsonProperty("check_id") Integer checkId,
        @NotNull @JsonProperty("competitor_id") Integer competitorId,
        @NotNull @JsonProperty("missing_variables") List<String> missingVariables
    ) {
    }

    public record AgentStatus(
        @NotNull Integer id,
        @NotNull String name,
        @NotNull Boolean enabled,
        @JsonProperty("last_seen_at") Instant lastSeenAt,
        @JsonProperty("agent_version") String agentVersion
    ) {
    }
}
