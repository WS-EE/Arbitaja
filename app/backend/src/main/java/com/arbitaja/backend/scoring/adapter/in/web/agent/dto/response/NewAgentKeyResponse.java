package com.arbitaja.backend.scoring.adapter.in.web.agent.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;

/** A new agent key: {@code key} is the secret, shown this once and never again. */
public record NewAgentKeyResponse(
    @NotNull Integer id,
    @NotNull @JsonProperty("key_prefix") String keyPrefix,
    @NotNull String key,
    @NotNull @JsonProperty("expires_at") Instant expiresAt
) {
    /** Never prints the secret. */
    @Override
    public String toString() {
        return "NewAgentKeyResponse[id=" + id + ", keyPrefix=" + keyPrefix + ", expiresAt=" + expiresAt + "]";
    }
}
