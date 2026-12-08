package com.arbitaja.backend.pam.adapter.in.web.apikey.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;

public record ApiKeySettingsResponse(
    @NotNull @JsonProperty("default_lifetime_days") int defaultLifetimeDays,
    @NotNull @JsonProperty("max_lifetime_days") int maxLifetimeDays,
    @NotNull @JsonProperty("expiry_warning_days") int expiryWarningDays,
    @NotNull @JsonProperty("max_active_per_user") int maxActivePerUser
) {
}
