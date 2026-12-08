package com.arbitaja.backend.pam.adapter.in.web.permission.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

public record PermissionResponse(
    @NotNull
    Integer id,
    @NotNull
    String name,
    @NotNull
    @Schema(description = "Stable key checked by the code: OPERATION_OBJECT", example = "VIEW_USERS")
    String key,
    @NotNull
    @Schema(description = "The operation", example = "view")
    String operation,
    @NotNull
    @JsonProperty("object_type")
    @Schema(description = "The object type", example = "user")
    String objectType,
    @NotNull
    @Schema(description = "Whether a role assigned within one competition may grant it")
    boolean scopable,
    String description
) {
}
