package com.arbitaja.backend.scoring.adapter.in.web.agent.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/** A batch of at most 100 outcomes (spec 0023). */
public record ReportOutcomesRequest(
    @NotNull
    @Size(max = 100)
    List<@Valid @NotNull CheckOutcomeRequest> outcomes
) {
}
