package com.arbitaja.backend.scoring.adapter.in.web.check.dto.response;

import com.arbitaja.backend.scoring.adapter.in.web.history.dto.response.ScoringHistoryEntryResponse;
import jakarta.validation.constraints.NotNull;

/** Release to agent: {@code recorded} is the latest run's score when it was recorded at once, else null. */
public record ReleasedScoreResponse(
    @NotNull Boolean released,
    ScoringHistoryEntryResponse recorded
) {
}
