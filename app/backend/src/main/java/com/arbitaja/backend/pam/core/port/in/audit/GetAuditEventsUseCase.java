package com.arbitaja.backend.pam.core.port.in.audit;

import com.arbitaja.backend.pam.core.domain.enums.AuditAction;
import com.arbitaja.backend.pam.core.domain.model.AuditEvent;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/**
 * Reads the audit trail. Every filter is optional.
 */
public interface GetAuditEventsUseCase {

    Page<AuditEvent> getAuditEvents(AuditAction action, Integer actorUserId, Integer targetUserId, Integer roleId,
                                    Pageable pageable);
}
