package com.arbitaja.backend.scoring.adapter.in.web.check.dto.response;

import jakarta.validation.constraints.NotNull;

public record CheckScriptResponse(
    @NotNull Integer id,
    @NotNull String name,
    @NotNull String interpreter,
    @NotNull String body,
    @NotNull String sha256
) {
}
