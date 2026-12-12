package com.arbitaja.backend.competition.core.port.out.audit;

import com.arbitaja.backend.competition.core.domain.enums.CompetitionAuditAction;
import lombok.NonNull;

import java.util.Map;

/**
 * Writes an audit event in the current transaction (PAM's audit log). If the write fails, the change
 * it describes rolls back.
 */
public interface CompetitionAuditPort {

    void record(@NonNull CompetitionAuditAction action, Integer competitionId, Map<String, Object> details);
}
