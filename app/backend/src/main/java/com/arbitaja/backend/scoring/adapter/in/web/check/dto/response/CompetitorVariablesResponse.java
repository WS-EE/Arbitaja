package com.arbitaja.backend.scoring.adapter.in.web.check.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;

import java.util.List;
import java.util.Map;

/** A competitor's variables, and the target hosts and checks they can't fill ("target host web: team"),
 * and their own scoring agent, if they have one. */
public record CompetitorVariablesResponse(
    @NotNull @JsonProperty("competitor_id") Integer competitorId,
    @JsonProperty("display_name") String displayName,
    @NotNull Map<String, String> variables,
    @NotNull List<String> unfilled,
    @JsonProperty("agent_id") Integer agentId
) {
}
