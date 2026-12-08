package com.arbitaja.backend.pam.adapter.in.web.role.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

import java.util.List;

@Schema(description = "A role's place in the role hierarchy: a senior role has its juniors' permissions")
public record RoleHierarchyResponse(
    @NotNull @JsonProperty("role_id") Integer roleId,
    @NotNull @JsonProperty("role_name") String roleName,
    @NotNull @Schema(description = "Roles this role inherits directly") List<RoleRefResponse> juniors,
    @NotNull @Schema(description = "Roles that inherit this role directly") List<RoleRefResponse> seniors
) {
}
