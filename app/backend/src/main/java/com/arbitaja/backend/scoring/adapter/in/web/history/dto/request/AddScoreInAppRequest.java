package com.arbitaja.backend.scoring.adapter.in.web.history.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;

/** The Add score form (spec 0024): {@code POST /v2/scoring/history} without {@code competition_id}, which is in the path. */
public record AddScoreInAppRequest(
    @NotNull
    @JsonProperty("competitor_id")
    Integer competitorId,
    @NotNull
    @JsonProperty("criteria_id")
    Integer criteriaId,
    // No @PositiveOrZero: the shared points rule answers with the documented message.
    @NotNull
    Double points
) {
}
