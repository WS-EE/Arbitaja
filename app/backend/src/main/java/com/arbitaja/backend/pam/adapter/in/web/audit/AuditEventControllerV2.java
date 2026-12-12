package com.arbitaja.backend.pam.adapter.in.web.audit;

import com.arbitaja.backend.common.PagedResponse;
import com.arbitaja.backend.pam.adapter.in.web.annotations.RequiresPermission;
import com.arbitaja.backend.pam.adapter.in.web.audit.dto.response.AuditEventResponse;
import com.arbitaja.backend.pam.core.domain.enums.AuditAction;
import com.arbitaja.backend.pam.core.domain.model.AuditEvent;
import com.arbitaja.backend.pam.core.port.in.audit.GetAuditEventsUseCase;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import static com.arbitaja.backend.pam.core.domain.enums.PermissionCode.VIEW_AUDIT_LOG;

/**
 * The audit trail of administrative functions (spec 0005, review functions).
 */
@RestController
@RequestMapping("/v2/audit-events")
@RequiredArgsConstructor
@Tag(name = "Audit Log v2", description = "Audit trail of role, permission and user changes")
public class AuditEventControllerV2 {

    private final GetAuditEventsUseCase getAuditEventsUseCase;

    @Operation(summary = "List audit events", description = "Newest first; every filter is optional")
    @SecurityRequirement(name = "basicAuth")
    @GetMapping
    @RequiresPermission(VIEW_AUDIT_LOG)
    public ResponseEntity<PagedResponse<AuditEventResponse>> getAuditEvents(
        @RequestParam(required = false) AuditAction action,
        @RequestParam(name = "actor_user_id", required = false) Integer actorUserId,
        @RequestParam(name = "target_user_id", required = false) Integer targetUserId,
        @RequestParam(name = "role_id", required = false) Integer roleId,
        @PageableDefault(size = 20, sort = "id", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(PagedResponse.from(
            getAuditEventsUseCase.getAuditEvents(action, actorUserId, targetUserId, roleId, pageable)
                .map(AuditEventControllerV2::toResponse)));
    }

    private static AuditEventResponse toResponse(AuditEvent event) {
        return new AuditEventResponse(event.getId(), event.getOccurredAt(), event.getActorUserId(),
            event.getAction(), event.getTargetUserId(), event.getRoleId(), event.getPermissionId(),
            event.getCompetitionId(), event.getDetails());
    }
}
