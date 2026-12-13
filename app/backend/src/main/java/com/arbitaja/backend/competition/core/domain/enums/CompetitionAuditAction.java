package com.arbitaja.backend.competition.core.domain.enums;

/**
 * Audit actions the competition module writes (spec 0024). The names match PAM's
 * {@code AuditAction}, which stores them by name: never rename one.
 */
public enum CompetitionAuditAction {
    COMPETITION_ARCHIVED,
    COMPETITION_UNARCHIVED,
    COMPETITION_DELETED,
    COMPETITION_RESTORED,
    DELETED_DATA_PURGED
}
