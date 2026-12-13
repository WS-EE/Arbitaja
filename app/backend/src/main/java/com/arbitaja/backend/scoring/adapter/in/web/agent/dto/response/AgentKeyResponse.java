package com.arbitaja.backend.scoring.adapter.in.web.agent.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;

/** An agent key without its secret. */
public record AgentKeyResponse(
    @NotNull Integer id,
    @NotNull @JsonProperty("key_prefix") String keyPrefix,
    @NotNull @JsonProperty("created_at") Instant createdAt,
    @NotNull @JsonProperty("expires_at") Instant expiresAt,
    @JsonProperty("last_used_at") Instant lastUsedAt,
    @JsonProperty("revoked_at") Instant revokedAt
) {
}
