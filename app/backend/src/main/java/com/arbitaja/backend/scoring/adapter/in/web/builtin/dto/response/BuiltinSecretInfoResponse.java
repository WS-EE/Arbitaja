package com.arbitaja.backend.scoring.adapter.in.web.builtin.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;

/** Whether a secret is set, never the secret: a private key's fingerprint, when and by whom (spec 0042). */
public record BuiltinSecretInfoResponse(
    @NotNull Boolean set,
    String fingerprint,
    @JsonProperty("set_at") Instant setAt,
    @JsonProperty("set_by") String setBy
) {
}
