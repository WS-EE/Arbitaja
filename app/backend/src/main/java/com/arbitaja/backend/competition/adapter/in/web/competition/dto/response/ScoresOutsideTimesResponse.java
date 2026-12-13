package com.arbitaja.backend.competition.adapter.in.web.competition.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;

/**
 * Current scores outside the asked times (spec 0027): before the start, with the earliest, and after the end,
 * with the latest. The times are null when the count is 0.
 */
public record ScoresOutsideTimesResponse(
    @NotNull @JsonProperty("scores_before_start") Long scoresBeforeStart,
    @JsonProperty("first_before_start") Instant firstBeforeStart,
    @NotNull @JsonProperty("scores_after_end") Long scoresAfterEnd,
    @JsonProperty("last_after_end") Instant lastAfterEnd
) {
}
