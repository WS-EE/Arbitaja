package com.arbitaja.backend.scoring.adapter.in.web.check.dto.request;

import jakarta.validation.constraints.NotNull;

/** Set points (spec 0023): 0 up to the criterion's total, decimals allowed. */
public record SetPointsRequest(
    // No @PositiveOrZero: the shared points rule answers with the documented message.
    @NotNull
    Double points
) {
}
