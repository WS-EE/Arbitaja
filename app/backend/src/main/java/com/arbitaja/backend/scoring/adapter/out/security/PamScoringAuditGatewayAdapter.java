package com.arbitaja.backend.scoring.adapter.out.security;

import com.arbitaja.backend.pam.core.domain.enums.AuditAction;
import com.arbitaja.backend.pam.core.port.in.audit.RecordAuditEventUseCase;
import com.arbitaja.backend.scoring.core.domain.enums.ScoringAuditAction;
import com.arbitaja.backend.scoring.core.port.out.audit.ScoringAuditPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Outbound adapter writing scoring's audit events through PAM (spec 0024).
 */
@Component
@RequiredArgsConstructor
public class PamScoringAuditGatewayAdapter implements ScoringAuditPort {

    private final RecordAuditEventUseCase recordAuditEvent;

    @Override
    public void record(@NonNull ScoringAuditAction action, Integer competitionId, Map<String, Object> details) {
        recordAuditEvent.record(AuditAction.valueOf(action.name()), competitionId, null, details);
    }
}
