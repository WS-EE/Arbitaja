package com.arbitaja.backend.scoring.adapter.in.web.dashboard.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

public record CriterionResultResponse(
    @JsonProperty("criterion_id")
    @NotNull Integer criterionId,
    @JsonProperty("criterion_name")
    @NotNull String criterionName,
    @NotNull Double points,
    @JsonProperty("total_points")
    Double totalPoints,
    @JsonProperty("recorded_by")
    @Schema(description = "Who recorded the current score; only for viewers with VIEW_UNPUBLISHED_RESULTS, otherwise null")
    String recordedBy
) {
}
