package com.arbitaja.backend.pam.core.port.out.audit;

import com.arbitaja.backend.pam.core.domain.enums.AuditAction;
import com.arbitaja.backend.pam.core.domain.model.AuditEvent;
import lombok.NonNull;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/**
 * Output port for the audit trail ({@code audit_event}).
 */
public interface AuditEventRepositoryPort {

    void record(@NonNull AuditEvent event);

    /** Every filter is optional; null means "any". */
    Page<AuditEvent> findPaged(AuditAction action, Integer actorUserId, Integer targetUserId, Integer roleId,
                               Pageable pageable);
}
