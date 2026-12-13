package com.arbitaja.backend.scoring.adapter.in.web.history.dto.response;

import jakarta.validation.constraints.NotNull;

import java.util.List;

/** The competitor and criterion lists of the history filters, removed and unlinked ones marked (spec 0024). */
public record HistoryFilterOptionsResponse(
    @NotNull List<HistoryRefResponse> competitors,
    @NotNull List<HistoryRefResponse> criteria
) {
}
