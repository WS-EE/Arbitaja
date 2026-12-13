package com.arbitaja.backend.scoring.adapter.in.web.history.dto.response;

import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.List;

/** What deleting by the history table's filters would remove (spec 0024). */
public record HistorySummaryResponse(
    @NotNull Long count,
    @NotNull List<HistoryRefResponse> competitors,
    @NotNull List<HistoryRefResponse> criteria,
    Instant first,
    Instant last
) {
}
