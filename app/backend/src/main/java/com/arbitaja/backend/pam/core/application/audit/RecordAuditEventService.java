package com.arbitaja.backend.pam.core.application.audit;

import com.arbitaja.backend.pam.core.domain.enums.AuditAction;
import com.arbitaja.backend.pam.core.domain.model.AuditEvent;
import com.arbitaja.backend.pam.core.port.in.audit.RecordAuditEventUseCase;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Audit events of other modules' changes (spec 0024). MANDATORY: there is always a change to audit,
 * and the event must commit or roll back with it.
 */
@Service
@RequiredArgsConstructor
public class RecordAuditEventService implements RecordAuditEventUseCase {

    private final AuditTrail auditTrail;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(@NonNull AuditAction action, Integer competitionId, Integer targetUserId,
                       Map<String, Object> details) {
        Map<String, Object> kept = new LinkedHashMap<>();
        if (details != null) {
            details.forEach((name, value) -> {
                if (value != null) {
                    kept.put(name, value);
                }
            });
        }
        auditTrail.record(AuditEvent.builder()
            .action(action)
            .competitionId(competitionId)
            .targetUserId(targetUserId)
            .details(kept));
    }
}
