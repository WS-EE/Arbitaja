package com.arbitaja.backend.pam.adapter.in.web.user.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/** One role assignment: a role, globally or limited to one competition. */
public record RoleAssignmentRequest(
    @NotNull @JsonProperty("role_id") Integer roleId,
    @JsonProperty("competition_id")
    @Schema(description = "Limit the assignment to this competition; leave out for a global assignment")
    Integer competitionId
) {
}
