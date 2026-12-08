package com.arbitaja.backend.pam.adapter.in.web.sod.dto.response;

import com.arbitaja.backend.pam.adapter.in.web.role.dto.response.RoleRefResponse;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.List;

@Schema(description = "A separation-of-duties set: fewer than cardinality of its roles per user (static) or per session (dynamic)")
public record SodConstraintResponse(
    @NotNull Integer id,
    @NotNull String name,
    @NotNull @Schema(allowableValues = {"static", "dynamic"}) String kind,
    @NotNull Integer cardinality,
    @NotNull List<RoleRefResponse> roles,
    @JsonProperty("created_at") Instant createdAt,
    @JsonProperty("changed_at") Instant changedAt
) {
}
