package com.arbitaja.backend.scoring.adapter.in.web.builtin.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;

/**
 * The login the built-in agent will use (spec 0042), each part with where it comes from ("server default",
 * "competition default", "host's own"); {@code missing} says what is lacking, or is null.
 */
public record BuiltinEffectiveLoginResponse(
    String user,
    @JsonProperty("user_from") String userFrom,
    Integer port,
    @JsonProperty("port_from") String portFrom,
    @JsonProperty("key_fingerprint") String keyFingerprint,
    @JsonProperty("key_from") String keyFrom,
    @NotNull Boolean password,
    @JsonProperty("password_from") String passwordFrom,
    String missing
) {
}
