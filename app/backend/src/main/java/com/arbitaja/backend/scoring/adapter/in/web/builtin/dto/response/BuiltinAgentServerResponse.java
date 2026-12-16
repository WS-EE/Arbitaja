package com.arbitaja.backend.scoring.adapter.in.web.builtin.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.List;

/**
 * The server's built-in agent settings (spec 0042): whether it runs (the most recent poll over every
 * competition and its version), host key checking, the default logins, and the competitions allowed to use them.
 */
public record BuiltinAgentServerResponse(
    @JsonProperty("last_seen_at") Instant lastSeenAt,
    @JsonProperty("agent_version") String agentVersion,
    @NotNull @JsonProperty("competition_count") Integer competitionCount,
    @NotNull @JsonProperty("enabled_count") Integer enabledCount,
    @NotNull @JsonProperty("host_key_checking") String hostKeyChecking,
    @JsonProperty("updated_at") Instant updatedAt,
    @JsonProperty("updated_by") String updatedBy,
    @NotNull @JsonProperty("default_login") BuiltinLoginResponse defaultLogin,
    @NotNull @JsonProperty("default_jump_login") BuiltinLoginResponse defaultJumpLogin,
    @NotNull List<BuiltinCompetitionChoiceResponse> competitions
) {
}
