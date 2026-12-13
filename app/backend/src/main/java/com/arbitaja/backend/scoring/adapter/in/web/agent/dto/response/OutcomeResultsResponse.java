package com.arbitaja.backend.scoring.adapter.in.web.agent.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;

import java.util.List;
import java.util.UUID;

/** One status per reported outcome, in the order sent (spec 0023). */
public record OutcomeResultsResponse(
    @NotNull List<OutcomeResult> results
) {
    /** {@code status}: recorded, unchanged, held or refused; {@code message} says why, when there is a reason. */
    public record OutcomeResult(
        @JsonProperty("run_id") UUID runId,
        @NotNull String status,
        String message
    ) {
    }
}
