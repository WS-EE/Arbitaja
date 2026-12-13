package com.arbitaja.backend.scoring.core.port.out.audit;

import com.arbitaja.backend.scoring.core.domain.enums.ScoringAuditAction;
import lombok.NonNull;

import java.util.Map;

/**
 * Writes an audit event in the current transaction (PAM's audit log). If the write fails, the change
 * it describes rolls back.
 */
public interface ScoringAuditPort {

    void record(@NonNull ScoringAuditAction action, Integer competitionId, Map<String, Object> details);
}
