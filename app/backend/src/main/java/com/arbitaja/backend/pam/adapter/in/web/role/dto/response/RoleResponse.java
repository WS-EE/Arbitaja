package com.arbitaja.backend.pam.adapter.in.web.role.dto.response;

import com.arbitaja.backend.pam.core.domain.enums.PermissionCode;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

import java.util.List;

public record RoleResponse(
    @NotNull
    Integer id,
    @NotNull
    String name,
    String description,
    @NotNull
    @JsonProperty("is_system")
    @Schema(description = "A role the system relies on: it can't be renamed or deleted")
    boolean system,
    @NotNull
    @JsonProperty("assignable_scope")
    @Schema(description = "Where the role may be assigned", allowableValues = {"global", "competition", "any"})
    String assignableScope,
    @NotNull
    @Schema(description = "Permission keys granted directly to the role")
    List<PermissionCode> permissions
) {

}
