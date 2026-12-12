package com.arbitaja.backend.competition.adapter.out.security;

import com.arbitaja.backend.competition.core.domain.enums.CompetitionAuditAction;
import com.arbitaja.backend.competition.core.port.out.audit.CompetitionAuditPort;
import com.arbitaja.backend.pam.core.domain.enums.AuditAction;
import com.arbitaja.backend.pam.core.port.in.audit.RecordAuditEventUseCase;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Outbound adapter writing the competition module's audit events through PAM (spec 0024).
 */
@Component
@RequiredArgsConstructor
public class PamCompetitionAuditGatewayAdapter implements CompetitionAuditPort {

    private final RecordAuditEventUseCase recordAuditEvent;

    @Override
    public void record(@NonNull CompetitionAuditAction action, Integer competitionId, Map<String, Object> details) {
        recordAuditEvent.record(AuditAction.valueOf(action.name()), competitionId, null, details);
    }
}
