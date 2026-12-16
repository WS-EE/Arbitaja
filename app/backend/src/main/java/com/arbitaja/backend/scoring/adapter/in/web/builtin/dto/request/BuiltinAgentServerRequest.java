package com.arbitaja.backend.scoring.adapter.in.web.builtin.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;

/** The server's built-in agent settings (spec 0042): host key checking and the two default logins. */
public record BuiltinAgentServerRequest(
    @NotNull @JsonProperty("host_key_checking") String hostKeyChecking,
    @JsonProperty("default_login") BuiltinLoginRequest defaultLogin,
    @JsonProperty("default_jump_login") BuiltinLoginRequest defaultJumpLogin
) {
}
