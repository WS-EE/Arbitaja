package com.arbitaja.backend.competition.adapter.in.web.competitor.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;

/** Spec 0034: the user to link a competitor to. */
public record LinkCompetitorUserRequest(
    @NotNull
    @JsonProperty("user_id")
    Integer userId
) {
}
