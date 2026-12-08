package com.arbitaja.backend.pam.adapter.in.web.sod.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

import java.util.List;

public record SodConstraintRequest(
    @NotNull String name,
    @NotNull
    @Schema(description = "static: no user may be authorized for this many of the roles; dynamic: no session may have them active",
        allowableValues = {"static", "dynamic"})
    String kind,
    @NotNull
    @Schema(description = "How many of the roles are too many: at least 2, at most the number of roles")
    Integer cardinality,
    @NotNull @JsonProperty("role_ids") List<Integer> roleIds
) {
}
