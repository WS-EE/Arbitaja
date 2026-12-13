package com.arbitaja.backend.scoring.adapter.in.web.agent.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Registers or changes a scoring agent (specs 0023, 0030). Omitted fields keep their value, or the default when
 * registering: enabled, no address limit, 120 seconds between rounds, 8 runs at a time, no competitors.
 * {@code competitor_ids}: the competitors whose default agent it is; given, it replaces the list.
 */
public record ScoringAgentRequest(
    String name,
    Boolean enabled,
    @Size(max = 50)
    @JsonProperty("allowed_addresses")
    List<String> allowedAddresses,
    @JsonProperty("round_interval_seconds")
    Integer roundIntervalSeconds,
    Integer concurrency,
    @Size(max = 1000)
    @JsonProperty("competitor_ids")
    List<Integer> competitorIds
) {
}
