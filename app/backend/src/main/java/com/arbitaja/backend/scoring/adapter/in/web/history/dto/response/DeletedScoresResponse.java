package com.arbitaja.backend.scoring.adapter.in.web.history.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;

import java.util.List;
import java.util.UUID;

/**
 * The outcome of a delete (spec 0024): how many rows the filter matched, every row moved to the archive
 * (correction chains included), and for a single row the row that counts now ({@code null}: no score).
 */
public record DeletedScoresResponse(
    @JsonProperty("batch_id") UUID batchId,
    @NotNull Integer matched,
    @NotNull List<ScoringHistoryEntryResponse> removed,
    @JsonProperty("now_current") ScoringHistoryEntryResponse nowCurrent
) {
}
