package com.arbitaja.backend.scoring.adapter.in.web.check.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;

/** A target host (spec 0023): addresses may hold placeholders such as {@code 10.0.{{team}}.10}. */
public record TargetHostRequest(
    String name,
    String address,
    @JsonProperty("jump_address")
    String jumpAddress
) {
}
