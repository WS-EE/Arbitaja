package com.arbitaja.backend.scoring.core.domain.enums;

/**
 * Scoring permission keys consumed by inbound adapters. The names match PAM's
 * {@code PermissionCode}.
 */
public enum ScoringPermissionCode {
    VIEW_SCORING_RESULTS,
    VIEW_UNPUBLISHED_RESULTS,
    MANAGE_SCORING_CRITERIA,
    RECORD_SCORING_RESULTS
}
