package com.arbitaja.backend.pam.adapter.in.web.user.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;

@Schema(description = "A role assignment (user_role): which user has which role, and who granted it")
public record RoleAssignmentResponse(
    @NotNull Integer id,
    @NotNull @JsonProperty("user_id") Integer userId,
    @NotNull String username,
    @NotNull @JsonProperty("role_id") Integer roleId,
    @NotNull @JsonProperty("role_name") String roleName,
    @JsonProperty("granted_by_user_id")
    @Schema(description = "Null for the default role, assignments made before grantors were recorded, and deleted grantors")
    Integer grantedByUserId,
    @JsonProperty("granted_by_username") String grantedByUsername,
    @JsonProperty("created_at") Instant createdAt,
    @JsonProperty("competition_id")
    @Schema(description = "The competition the assignment is limited to; null for a global assignment")
    Integer competitionId,
    @JsonProperty("competition_name") String competitionName,
    @JsonProperty("inherited_from")
    @Schema(description = "Only with inherited=true: the assigned role this role is inherited through; null for the assignment itself")
    String inheritedFrom
) {
}
