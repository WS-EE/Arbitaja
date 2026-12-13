package com.arbitaja.backend.scoring.adapter.in.web.agent.dto.response;

import jakarta.validation.constraints.NotNull;

/** A newly registered agent with its key, whose secret is shown this once. */
public record RegisteredAgentResponse(
    @NotNull ScoringAgentResponse agent,
    @NotNull NewAgentKeyResponse key
) {
}
