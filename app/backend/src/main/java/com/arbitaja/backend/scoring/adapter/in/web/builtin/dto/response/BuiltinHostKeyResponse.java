package com.arbitaja.backend.scoring.adapter.in.web.builtin.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;

/** A host key the built-in agent trusts (spec 0042): entered by hand ({@code source} "entered") or learned. */
public record BuiltinHostKeyResponse(
    @NotNull @JsonProperty("host_name") String hostName,
    @NotNull @JsonProperty("key_type") String keyType,
    @NotNull String fingerprint,
    @NotNull String source,
    @JsonProperty("added_at") Instant addedAt,
    @JsonProperty("added_by") String addedBy
) {
}
