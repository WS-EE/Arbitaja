package com.arbitaja.backend.scoring.adapter.in.web.criterion.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;

public record ScoringCriterionResponse(
    @NotNull Integer id,
    @NotNull String name,
    String description,
    @JsonProperty("is_manual")
    Boolean manual,
    @JsonProperty("total_points")
    @NotNull Double totalPoints,
    @JsonProperty("expected_result")
    String expectedResult,
    @JsonProperty("visibility_level")
    Integer visibilityLevel
) {
}
