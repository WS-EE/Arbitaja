package com.arbitaja.backend.scoring.adapter.in.web.history.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/** Ids of deleted score rows to put back with their chains (spec 0024), and an optional reason (spec 0035). */
public record RestoreScoresRequest(
    @NotEmpty List<@NotNull Integer> ids,
    @Size(max = 500)
    @Schema(description = "Why, up to 500 characters; blank means none")
    String reason
) {
    public RestoreScoresRequest(List<Integer> ids) {
        this(ids, null);
    }
}
