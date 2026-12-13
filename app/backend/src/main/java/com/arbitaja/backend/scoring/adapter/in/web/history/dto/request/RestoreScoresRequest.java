package com.arbitaja.backend.scoring.adapter.in.web.history.dto.request;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;

/** Ids of deleted score rows to put back with their chains (spec 0024). */
public record RestoreScoresRequest(@NotEmpty List<@NotNull Integer> ids) {
}
