package com.arbitaja.backend.scoring.adapter.in.web.check.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;

public record TargetHostResponse(
    @NotNull Integer id,
    @NotNull String name,
    @NotNull String address,
    @JsonProperty("jump_address") String jumpAddress
) {
}
