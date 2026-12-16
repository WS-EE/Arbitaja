package com.arbitaja.backend.scoring.adapter.in.web.builtin.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * A competition's built-in agent logins (spec 0042). {@code host_key_checking} strict or accept-new, or null
 * for the server's setting; {@code logins} replaces the users and ports of every login (secrets stay).
 */
public record BuiltinAgentCompetitionRequest(
    @JsonProperty("host_key_checking") String hostKeyChecking,
    List<BuiltinLoginRequest> logins
) {
}
