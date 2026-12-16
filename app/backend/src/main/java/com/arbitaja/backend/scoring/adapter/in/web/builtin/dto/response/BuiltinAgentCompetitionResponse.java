package com.arbitaja.backend.scoring.adapter.in.web.builtin.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;

import java.util.List;

/** A competition's built-in agent logins and what the agent will use per target host (spec 0042). */
public record BuiltinAgentCompetitionResponse(
    @NotNull @JsonProperty("use_server_logins") Boolean useServerLogins,
    @JsonProperty("host_key_checking") String hostKeyChecking,
    @NotNull @JsonProperty("server_host_key_checking") String serverHostKeyChecking,
    @NotNull List<BuiltinLoginResponse> logins,
    @NotNull List<BuiltinHostLoginResponse> hosts
) {
}
