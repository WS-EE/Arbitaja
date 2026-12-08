package com.arbitaja.backend.pam.adapter.in.web.session.dto.response;

import com.arbitaja.backend.pam.adapter.in.web.user.dto.response.RoleAssignmentResponse;
import com.arbitaja.backend.pam.core.domain.enums.PermissionCode;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

import java.util.List;
import java.util.Map;

public record SessionResponse(
    @NotNull @JsonProperty("user_id") Integer userId,
    @NotNull String username,
    @NotNull List<RoleAssignmentResponse> assignments,
    @NotNull
    @Schema(description = "Effective permission keys in the global scope")
    List<PermissionCode> permissions,
    @NotNull
    @JsonProperty("competition_permissions")
    @Schema(description = "Effective permission keys per competition id, for every competition where they differ "
        + "from the global ones; use the global keys for any other competition")
    Map<String, List<PermissionCode>> competitionPermissions,
    @NotNull
    @JsonProperty("switchable_roles")
    @Schema(description = "Your roles from dynamic separation-of-duties sets: switch them on with PUT active-roles. "
        + "Every other role is always active.")
    List<com.arbitaja.backend.pam.adapter.in.web.role.dto.response.RoleRefResponse> switchableRoles,
    @NotNull
    @JsonProperty("active_role_ids")
    @Schema(description = "The switchable roles that are on in this session")
    List<Integer> activeRoleIds
) {
}
