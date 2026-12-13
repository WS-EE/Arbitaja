package com.arbitaja.backend.competition.core.domain.enums;

/**
 * Competition-management permission keys consumed by inbound adapters. The names match
 * PAM's {@code PermissionCode}.
 */
public enum CompetitionPermissionCode {
    VIEW_COMPETITIONS,
    MANAGE_COMPETITIONS,
    VIEW_COMPETITORS,
    MANAGE_COMPETITORS,
    VIEW_SCHOOLS,
    MANAGE_SCHOOLS,
    /** Only to decide whether a competition response shows the organizer's username (spec 0015). */
    VIEW_USERS,
    // spec 0024: the competition lifecycle
    ARCHIVE_COMPETITIONS,
    UNARCHIVE_COMPETITIONS,
    RESTORE_COMPETITIONS,
    DELETE_SCORING_RESULTS
}
