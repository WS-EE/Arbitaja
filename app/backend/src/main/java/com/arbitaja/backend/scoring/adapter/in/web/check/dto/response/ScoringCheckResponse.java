package com.arbitaja.backend.scoring.adapter.in.web.check.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;

public record ScoringCheckResponse(
    @NotNull Integer id,
    @NotNull @JsonProperty("criterion_id") Integer criterionId,
    @NotNull @JsonProperty("agent_mode") String agentMode,
    @JsonProperty("agent_id") Integer agentId,
    @NotNull @JsonProperty("script_id") Integer scriptId,
    @JsonProperty("target_host_id") Integer targetHostId,
    @NotNull String transport,
    @NotNull @JsonProperty("match_rule") String matchRule,
    @JsonProperty("expected_output") String expectedOutput,
    @NotNull @JsonProperty("timeout_seconds") Integer timeoutSeconds,
    String args
) {
}
