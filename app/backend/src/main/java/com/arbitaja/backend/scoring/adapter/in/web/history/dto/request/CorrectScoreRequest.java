package com.arbitaja.backend.scoring.adapter.in.web.history.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** A correction's new points (spec 0024) and an optional reason (spec 0035). */
public record CorrectScoreRequest(
    @NotNull Double points,
    @Size(max = 500)
    @Schema(description = "Why, up to 500 characters; blank means none")
    String reason
) {
    public CorrectScoreRequest(Double points) {
        this(points, null);
    }
}
