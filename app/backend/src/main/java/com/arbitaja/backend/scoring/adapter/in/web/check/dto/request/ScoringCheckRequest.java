package com.arbitaja.backend.scoring.adapter.in.web.check.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * A check (spec 0023): transport local or ssh; match rule exit_code, exact, contains, wildcard or regex
 * (RE2); timeout 30 seconds by default, at most 300. agent_mode competition_default, competitor_default (the
 * default) or agent, with {@code agent_id} only for agent (spec 0030). The criterion can't change once the check
 * exists.
 */
public record ScoringCheckRequest(
    @JsonProperty("criterion_id")
    Integer criterionId,
    @JsonProperty("agent_mode")
    String agentMode,
    @JsonProperty("agent_id")
    Integer agentId,
    @JsonProperty("script_id")
    Integer scriptId,
    @JsonProperty("target_host_id")
    Integer targetHostId,
    String transport,
    @JsonProperty("match_rule")
    String matchRule,
    @JsonProperty("expected_output")
    String expectedOutput,
    @JsonProperty("timeout_seconds")
    Integer timeoutSeconds,
    String args
) {
}
