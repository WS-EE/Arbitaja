package com.arbitaja.backend.pam.adapter.in.web.apikey.dto.response;

import com.arbitaja.backend.pam.core.domain.enums.ApiKeyState;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;

@Schema(description = "A personal API key, without its secret")
public record ApiKeyResponse(
    @NotNull Integer id,
    @NotNull @JsonProperty("user_id") Integer userId,
    @NotNull @JsonProperty("owner_username") String ownerUsername,
    @NotNull String name,
    @NotNull @JsonProperty("key_prefix") @Schema(description = "The first characters of the key, e.g. arb_Xk3f9QaZ") String keyPrefix,
    @JsonProperty("competition_id") Integer competitionId,
    @JsonProperty("competition_name") String competitionName,
    @JsonProperty("created_by_username") String createdByUsername,
    @NotNull @JsonProperty("created_at") Instant createdAt,
    @NotNull @JsonProperty("expires_at") Instant expiresAt,
    @JsonProperty("last_used_at") Instant lastUsedAt,
    @JsonProperty("revoked_at") Instant revokedAt,
    @NotNull ApiKeyState state,
    @NotNull @JsonProperty("expires_soon") @Schema(description = "Active and expiring within API_KEY_EXPIRY_WARNING_DAYS") boolean expiresSoon
) {
}
