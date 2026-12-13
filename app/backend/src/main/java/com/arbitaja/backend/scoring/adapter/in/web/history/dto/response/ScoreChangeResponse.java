package com.arbitaja.backend.scoring.adapter.in.web.history.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * One entry of the Score changes view (spec 0024). {@code kind} is {@code CORRECTED}, {@code DELETED} or
 * {@code RESTORED}; corrections fill the score fields, deletes and restores the batch fields.
 */
public record ScoreChangeResponse(
    @NotNull String kind,
    Instant at,
    String by,
    @JsonProperty("score_id") Integer scoreId,
    @JsonProperty("replaces_id") Integer replacesId,
    @JsonProperty("score_time") Instant scoreTime,
    @JsonProperty("competitor_id") Integer competitorId,
    @JsonProperty("competitor_name") String competitorName,
    @JsonProperty("criteria_id") Integer criteriaId,
    @JsonProperty("criteria_name") String criteriaName,
    @JsonProperty("old_points") Double oldPoints,
    @JsonProperty("new_points") Double newPoints,
    @JsonProperty("original_recorded_by") String originalRecordedBy,
    @JsonProperty("batch_id") UUID batchId,
    Map<String, Object> filter,
    @JsonProperty("row_count") Integer rowCount,
    String reason
) {
}
