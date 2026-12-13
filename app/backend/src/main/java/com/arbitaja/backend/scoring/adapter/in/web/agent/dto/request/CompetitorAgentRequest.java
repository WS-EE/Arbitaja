package com.arbitaja.backend.scoring.adapter.in.web.agent.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Gives a competitor their own scoring agent (spec 0023): it runs the competitor's checks that name no agent.
 * A check that names an agent still runs there. {@code null} returns the competitor to the default agent.
 */
public record CompetitorAgentRequest(
    @JsonProperty("agent_id") Integer agentId
) {
}
