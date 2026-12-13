package com.arbitaja.backend.scoring.adapter.in.web.agent.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

/** One run's outcome, as the agent reports it (spec 0023). Output beyond 4 KB is cut on arrival. */
public record CheckOutcomeRequest(
    @NotNull
    @JsonProperty("run_id")
    UUID runId,
    @NotNull
    @JsonProperty("check_id")
    Integer checkId,
    @NotNull
    @JsonProperty("competitor_id")
    Integer competitorId,
    @NotNull
    @JsonProperty("started_at")
    Instant startedAt,
    @JsonProperty("duration_ms")
    Integer durationMs,
    /** pass, fail or error. */
    @NotNull
    String outcome,
    @Size(max = 65536)
    String stdout,
    @Size(max = 65536)
    String stderr
) {
}
