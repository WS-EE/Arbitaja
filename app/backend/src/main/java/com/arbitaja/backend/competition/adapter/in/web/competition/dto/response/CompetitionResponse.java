package com.arbitaja.backend.competition.adapter.in.web.competition.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Set;

public record CompetitionResponse(
    @NotNull
    Integer id,
    @NotNull
    String name,
    @JsonProperty("start_time")
    Timestamp startTime,
    @JsonProperty("end_time")
    Timestamp endTime,
    @JsonProperty("score_showtime")
    Timestamp scoreShowtime,
    @JsonProperty("publish_scores")
    Boolean publishScores,
    OrganizerResponse organizer,
    Set<CompetitorResponse> competitors,
    /** Set while archived (spec 0024): the competition is read-only. */
    @JsonProperty("archived_at")
    Instant archivedAt,
    /** Who archived it; filled only for viewers with VIEW_USERS, like the organizer's username. */
    @JsonProperty("archived_by")
    String archivedBy,
    /** Only in the response of {@code PUT /v2/competition/{id}} (spec 0027): current scores before the start. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonProperty("scores_before_start")
    Long scoresBeforeStart,
    /** Only in the response of {@code PUT /v2/competition/{id}} (spec 0027): current scores after the end. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonProperty("scores_after_end")
    Long scoresAfterEnd
) {
    /** {@code username} is filled only for viewers with VIEW_USERS (spec 0015). */
    public record OrganizerResponse(
        @NotNull
        Integer id,
        @JsonProperty("full_name")
        String fullName,
        String username
    ) {
    }

    /**
     * {@code display_name} follows the competitor's public display type and is always filled;
     * {@code full_name} and {@code alias} only for viewers with VIEW_COMPETITORS (spec 0015).
     * Named in OpenAPI so it doesn't clash with the competitor module's {@code CompetitorResponse}.
     */
    @Schema(name = "CompetitionCompetitorResponse")
    public record CompetitorResponse(
        @NotNull
        Integer id,
        @JsonProperty("display_name")
        String displayName,
        @JsonProperty("full_name")
        String fullName,
        String alias
    ) {
    }
}

