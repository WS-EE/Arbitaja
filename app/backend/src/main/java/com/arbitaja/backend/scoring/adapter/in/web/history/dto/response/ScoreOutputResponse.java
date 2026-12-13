package com.arbitaja.backend.scoring.adapter.in.web.history.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.UUID;

/**
 * The check output behind a score (spec 0035). It comes from competitors' machines: show it as plain text only
 * (decisions/0006.*).
 */
public record ScoreOutputResponse(
    @NotNull @JsonProperty("score_id") Integer scoreId,
    @Schema(description = "The row the output belongs to when the score is a correction based on it; else null")
    @JsonProperty("based_on_score_id") Integer basedOnScoreId,
    String stdout,
    String stderr,
    @Schema(description = "False for an agent score recorded before standard error was kept")
    @NotNull @JsonProperty("stderr_stored") Boolean stderrStored,
    @JsonProperty("run_id") UUID runId,
    @JsonProperty("run_started_at") Instant runStartedAt
) {
}
