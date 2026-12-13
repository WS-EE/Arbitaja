package com.arbitaja.backend.scoring.adapter.in.web.history.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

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
    Double points,
    @Size(max = 500)
    @Schema(description = "Why, up to 500 characters; blank means none")
    String reason
) {
    public AddScoreInAppRequest(Integer competitorId, Integer criteriaId, Double points) {
        this(competitorId, criteriaId, points, null);
    }
}
