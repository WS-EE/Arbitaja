package com.arbitaja.backend.competition.adapter.in.web.competition.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.sql.Timestamp;

public record CompetitionUpsertRequest(
    @NotBlank
    String name,
    // Required, but checked by Competition.validateTimes() with its own message (spec 0019).
    @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
    @JsonProperty("start_time")
    Timestamp startTime,
    @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
    @JsonProperty("end_time")
    Timestamp endTime,
    @JsonProperty("score_showtime")
    Timestamp scoreShowtime,
    @JsonProperty("publish_scores")
    Boolean publishScores,
    @NotNull(message = "OrganizerId must be provided")
    @JsonProperty("organizer_id")
    Integer organizerId
) {
}

