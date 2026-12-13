package com.arbitaja.backend.pam.core.port.in.audit;

import com.arbitaja.backend.pam.core.domain.enums.AuditAction;
import lombok.NonNull;

import java.util.Map;

/**
 * For the scoring and competition modules (spec 0024): writes one audit event in the caller's
 * transaction, so a change that rolls back leaves no event, and a failing audit write rolls the change
 * back. The actor is whoever makes the current request (none for the nightly purge).
 */
public interface RecordAuditEventUseCase {

    /**
     * @param details the names involved at this moment (ids have no foreign keys); null values are left out
     */
    void record(@NonNull AuditAction action, Integer competitionId, Integer targetUserId, Map<String, Object> details);
}
