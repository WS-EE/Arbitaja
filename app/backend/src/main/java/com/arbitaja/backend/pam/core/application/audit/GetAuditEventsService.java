package com.arbitaja.backend.pam.core.application.audit;

import com.arbitaja.backend.pam.core.domain.enums.AuditAction;
import com.arbitaja.backend.pam.core.domain.model.AuditEvent;
import com.arbitaja.backend.pam.core.port.in.audit.GetAuditEventsUseCase;
import com.arbitaja.backend.pam.core.port.out.audit.AuditEventRepositoryPort;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GetAuditEventsService implements GetAuditEventsUseCase {

    private final AuditEventRepositoryPort auditEvents;

    @Override
    public Page<AuditEvent> getAuditEvents(AuditAction action, Integer actorUserId, Integer targetUserId,
                                           Integer roleId, Pageable pageable) {
        return auditEvents.findPaged(action, actorUserId, targetUserId, roleId, pageable);
    }
}
