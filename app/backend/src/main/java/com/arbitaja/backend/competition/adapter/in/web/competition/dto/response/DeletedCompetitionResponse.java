package com.arbitaja.backend.competition.adapter.in.web.competition.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;

/** A deleted competition waiting for the purge (spec 0024). */
public record DeletedCompetitionResponse(
    @NotNull
    Integer id,
    @NotNull
    String name,
    @NotNull
    @JsonProperty("deleted_at")
    Instant deletedAt,
    @JsonProperty("deleted_by")
    String deletedBy,
    @JsonProperty("score_count")
    long scoreCount,
    @NotNull
    @JsonProperty("purge_date")
    Instant purgeDate
) {
}
