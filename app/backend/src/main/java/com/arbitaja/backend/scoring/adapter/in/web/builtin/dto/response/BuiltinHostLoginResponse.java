package com.arbitaja.backend.scoring.adapter.in.web.builtin.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;

/** A target host of the competition and the logins the built-in agent will use for it (spec 0042). */
public record BuiltinHostLoginResponse(
    @NotNull @JsonProperty("host_id") Integer hostId,
    @NotNull String name,
    @NotNull @JsonProperty("has_jump") Boolean hasJump,
    @NotNull BuiltinEffectiveLoginResponse target,
    @NotNull BuiltinEffectiveLoginResponse jump
) {
}
