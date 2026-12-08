package com.arbitaja.backend.pam.adapter.in.web.user.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * Every role assignment the user should have afterwards. {@code assignments} may limit roles to
 * a competition; {@code roleIds} is the older form, global assignments only. Send one of them.
 */
public record OverwriteUserRolesRequest(
    @Schema(description = "Global assignments only (older form); ignored when assignments is sent")
    List<Integer> roleIds,
    @Schema(description = "Every assignment: a role, globally or in one competition")
    List<RoleAssignmentRequest> assignments
) {

    public OverwriteUserRolesRequest(List<Integer> roleIds) {
        this(roleIds, null);
    }
}
