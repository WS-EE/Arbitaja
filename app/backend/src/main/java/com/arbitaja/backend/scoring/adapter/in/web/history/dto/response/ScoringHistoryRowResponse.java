package com.arbitaja.backend.scoring.adapter.in.web.history.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;

/** One row of the score history table (spec 0024). */
public record ScoringHistoryRowResponse(
    @NotNull Integer id,
    @NotNull @JsonProperty("score_time") Instant scoreTime,
    @NotNull @JsonProperty("competitor_id") Integer competitorId,
    @JsonProperty("competitor_name") String competitorName,
    @NotNull @JsonProperty("competitor_enrolled") Boolean competitorEnrolled,
    @NotNull @JsonProperty("criteria_id") Integer criteriaId,
    @JsonProperty("criteria_name") String criteriaName,
    @NotNull @JsonProperty("criteria_linked") Boolean criteriaLinked,
    @NotNull Double points,
    @JsonProperty("total_points") Double totalPoints,
    @JsonProperty("recorded_by") String recordedBy,
    @NotNull Boolean current,
    @JsonProperty("replaces_id") Integer replacesId,
    @JsonProperty("replaced_by_id") Integer replacedById,
    @JsonProperty("corrected_at") Instant correctedAt,
    @NotNull @JsonProperty("outside_competition_time") Boolean outsideCompetitionTime,
    @NotNull Boolean deleted,
    @JsonProperty("deleted_at") Instant deletedAt,
    @JsonProperty("deleted_by") String deletedBy,
    @JsonProperty("scoring_check_id") Integer scoringCheckId,
    String reason,
    @JsonProperty("deletion_reason") String deletionReason,
    @Schema(description = "The row whose check output this row shows (itself, or for a correction the nearest row up "
        + "its chain with output); null when there is none. Read it from .../{scoreId}/output.")
    @JsonProperty("output_score_id") Integer outputScoreId
) {
}
