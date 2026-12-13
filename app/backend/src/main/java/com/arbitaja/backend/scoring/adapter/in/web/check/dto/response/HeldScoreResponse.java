package com.arbitaja.backend.scoring.adapter.in.web.check.dto.response;

import com.arbitaja.backend.scoring.adapter.in.web.history.dto.response.ScoringHistoryEntryResponse;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;

/** The judge's points and the hold they placed (spec 0023). */
public record HeldScoreResponse(
    @NotNull ScoringHistoryEntryResponse score,
    @JsonProperty("held_by") String heldBy,
    @NotNull @JsonProperty("held_at") Instant heldAt
) {
}
