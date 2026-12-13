package com.arbitaja.backend.scoring.adapter.in.web.history.dto.request;

import jakarta.validation.constraints.NotNull;

/** A correction's new points (spec 0024). */
public record CorrectScoreRequest(@NotNull Double points) {
}
