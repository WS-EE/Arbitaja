package com.arbitaja.backend.pam.adapter.in.web.audit.dto.response;

import com.arbitaja.backend.pam.core.domain.enums.AuditAction;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

import java.time.OffsetDateTime;
import java.util.Map;

@Schema(description = "One entry of the audit trail. The ids may refer to rows deleted since; details keeps their names.")
public record AuditEventResponse(
    @NotNull Long id,
    @NotNull @JsonProperty("occurred_at") OffsetDateTime occurredAt,
    @JsonProperty("actor_user_id") Integer actorUserId,
    @NotNull AuditAction action,
    @JsonProperty("target_user_id") Integer targetUserId,
    @JsonProperty("role_id") Integer roleId,
    @JsonProperty("permission_id") Integer permissionId,
    @JsonProperty("competition_id") Integer competitionId,
    @Schema(description = "Names at the time of the event: actor_username, username, role_name, permission_key, ...")
    Map<String, Object> details
) {
}
