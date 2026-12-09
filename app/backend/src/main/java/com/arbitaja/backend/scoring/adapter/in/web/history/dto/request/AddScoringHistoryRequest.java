package com.arbitaja.backend.scoring.adapter.in.web.history.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;

public record AddScoringHistoryRequest(
    @NotNull
    @JsonProperty("competition_id")
    Integer competitionId,
    @NotNull
    @JsonProperty("competitor_id")
    Integer competitorId,
    @NotNull
    @JsonProperty("criteria_id")
    Integer criteriaId,
    // No @PositiveOrZero: RecordScoringHistoryService refuses negative points with the documented
    // message "Points given can't be negative" (docs/app/add_history.md), which scripts may match.
    @NotNull
    Double points
) {
}
