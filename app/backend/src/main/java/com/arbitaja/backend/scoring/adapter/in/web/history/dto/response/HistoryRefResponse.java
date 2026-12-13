package com.arbitaja.backend.scoring.adapter.in.web.history.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;

/**
 * A competitor or criterion in the history filters and summary.
 *
 * @param active   false for a competitor removed from the competition, or a criterion no longer linked to it
 * @param isManual in the filters, whether a criterion is scored by hand only; absent for competitors
 */
public record HistoryRefResponse(@NotNull Integer id, String name, @NotNull Boolean active,
                                 @JsonProperty("total_points") Double totalPoints,
                                 @JsonProperty("is_manual") Boolean isManual) {
}
