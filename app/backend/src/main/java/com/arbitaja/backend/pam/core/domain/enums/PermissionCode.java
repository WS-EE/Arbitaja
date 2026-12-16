package com.arbitaja.backend.pam.core.domain.enums;

/**
 * Every permission key the code checks. A permission is one operation on one object type,
 * named {@code OPERATION_OBJECT}; the {@code permission} table holds one row per key, inserted
 * by Liquibase only (spec 0005, decisions/0011.*). The module enums
 * ({@code CompetitionPermissionCode}, {@code ScoringPermissionCode}) use the same names.
 */
public enum PermissionCode {
    ACCESS_ADMIN_PANEL,
    VIEW_USERS,
    MANAGE_USERS,
    ASSIGN_ROLES,
    MANAGE_API_KEYS,
    VIEW_SIGNUPS,
    APPROVE_SIGNUPS,
    VIEW_ROLES,
    MANAGE_ROLES,
    VIEW_PERMISSIONS,
    MANAGE_SOD_CONSTRAINTS,
    VIEW_AUDIT_LOG,
    VIEW_COMPETITIONS,
    MANAGE_COMPETITIONS,
    VIEW_COMPETITORS,
    MANAGE_COMPETITORS,
    VIEW_SCHOOLS,
    MANAGE_SCHOOLS,
    VIEW_SCORING_RESULTS,
    VIEW_UNPUBLISHED_RESULTS,
    MANAGE_SCORING_CRITERIA,
    RECORD_SCORING_RESULTS,
    // spec 0024
    VIEW_SCORING_HISTORY,
    EDIT_SCORING_HISTORY,
    DELETE_SCORING_RESULTS,
    ARCHIVE_COMPETITIONS,
    UNARCHIVE_COMPETITIONS,
    RESTORE_COMPETITIONS,
    // spec 0023
    VIEW_SCORING_CHECKS,
    MANAGE_SCORING_CHECKS,
    MANAGE_SCORING_AGENTS,
    // spec 0030: the competition admin page; scopable, unlike ACCESS_ADMIN_PANEL (decisions/0031.*)
    ACCESS_COMPETITION_ADMIN,
    // spec 0042: the Server Built-in Agent's server-wide settings; global only
    MANAGE_BUILTIN_AGENT
}
