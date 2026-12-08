package com.arbitaja.backend.pam.adapter.in.web.apikey.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

public record CreateApiKeyRequest(
    @Schema(description = "What the key is for", example = "Ansible network checks", requiredMode = Schema.RequiredMode.REQUIRED)
    String name,
    @JsonProperty("competition_id")
    @Schema(description = "Limit the key to one competition; leave out for every competition its user may record in")
    Integer competitionId,
    @JsonProperty("expires_at")
    @Schema(description = "Expiry; leave out for API_KEY_DEFAULT_LIFETIME_DAYS. At most API_KEY_MAX_LIFETIME_DAYS ahead.")
    Instant expiresAt
) {
}
