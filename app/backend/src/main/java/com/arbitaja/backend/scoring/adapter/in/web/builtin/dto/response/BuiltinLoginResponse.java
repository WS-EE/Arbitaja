package com.arbitaja.backend.scoring.adapter.in.web.builtin.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;

/** A built-in agent login as saved (spec 0042), without secrets. */
public record BuiltinLoginResponse(
    @JsonProperty("host_id") Integer hostId,
    @JsonProperty("host_name") String hostName,
    @NotNull Boolean jump,
    String user,
    Integer port,
    @NotNull @JsonProperty("private_key") BuiltinSecretInfoResponse privateKey,
    @NotNull BuiltinSecretInfoResponse password
) {
}
