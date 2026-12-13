package com.arbitaja.backend.scoring.adapter.in.web.check.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/**
 * Set points (spec 0023): 0 up to the criterion's total, decimals allowed. {@code run_id} is the run shown to the
 * judge, whose output the score keeps (spec 0035); {@code reason} is optional.
 */
public record SetPointsRequest(
    // No @PositiveOrZero: the shared points rule answers with the documented message.
    @NotNull
    Double points,
    @JsonProperty("run_id")
    @Schema(description = "The run on screen. 409 if a newer run has replaced it; leave out when there is no run.")
    UUID runId,
    @Size(max = 500)
    @Schema(description = "Why, up to 500 characters; blank means none")
    String reason
) {
    public SetPointsRequest(Double points) {
        this(points, null, null);
    }
}
