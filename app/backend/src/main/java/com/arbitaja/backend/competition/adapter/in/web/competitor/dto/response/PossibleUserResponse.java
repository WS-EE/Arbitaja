package com.arbitaja.backend.competition.adapter.in.web.competitor.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;

/** Spec 0034: a user who may be the same person as a competitor (same email or full name). */
public record PossibleUserResponse(
    @NotNull
    Integer id,
    String username,
    @JsonProperty("full_name")
    String fullName,
    String email
) {
}
