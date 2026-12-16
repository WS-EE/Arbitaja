package com.arbitaja.backend.scoring.adapter.in.web.agent.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.List;

/**
 * A scoring agent and its keys (spec 0023); whether it is the competition's default agent and whose
 * competitors' default it is (spec 0030); whether it is the Server Built-in Agent (spec 0042).
 */
public record ScoringAgentResponse(
    @NotNull Integer id,
    @NotNull String name,
    @NotNull String username,
    @NotNull Boolean enabled,
    @NotNull @JsonProperty("allowed_addresses") List<String> allowedAddresses,
    @NotNull @JsonProperty("round_interval_seconds") Integer roundIntervalSeconds,
    @NotNull Integer concurrency,
    @JsonProperty("last_seen_at") Instant lastSeenAt,
    @JsonProperty("agent_version") String agentVersion,
    @JsonProperty("created_at") Instant createdAt,
    @NotNull List<AgentKeyResponse> keys,
    @NotNull @JsonProperty("is_default") Boolean isDefault,
    @NotNull @JsonProperty("competitor_ids") List<Integer> competitorIds,
    /** The Server Built-in Agent (spec 0042): no rename, delete, new key or allowed addresses. */
    @NotNull Boolean builtin
) {
}
