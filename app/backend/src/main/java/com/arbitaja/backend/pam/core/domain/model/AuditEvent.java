package com.arbitaja.backend.pam.core.domain.model;

import com.arbitaja.backend.pam.core.domain.enums.AuditAction;
import lombok.Builder;
import lombok.Getter;

import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One entry of the audit trail. The ids are plain values without foreign keys, so the entry
 * outlives the user, role or competition it is about; {@code details} keeps their names as
 * they were at the time.
 */
@Getter
@Builder
public class AuditEvent {

    private Long id;
    private OffsetDateTime occurredAt;
    private Integer actorUserId;
    private AuditAction action;
    private Integer targetUserId;
    private Integer roleId;
    private Integer permissionId;
    private Integer competitionId;
    private Map<String, Object> details;

    /** Builds a details map from name/value pairs, leaving out null values. */
    public static Map<String, Object> details(Object... namesAndValues) {
        Map<String, Object> details = new LinkedHashMap<>();
        for (int i = 0; i + 1 < namesAndValues.length; i += 2) {
            if (namesAndValues[i + 1] != null) {
                details.put(String.valueOf(namesAndValues[i]), namesAndValues[i + 1]);
            }
        }
        return details;
    }
}
