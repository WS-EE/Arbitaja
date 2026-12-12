package com.arbitaja.backend.pam.core.domain.enums;

/**
 * What an {@code audit_event} row records: the NIST RBAC administrative functions and user
 * account changes. Stored by name, so don't rename a constant once rows use it.
 */
public enum AuditAction {
    USER_CREATED,
    USER_DELETED,
    ROLE_CREATED,
    ROLE_UPDATED,
    ROLE_DELETED,
    PERMISSION_GRANTED,
    PERMISSION_REVOKED,
    ROLE_ASSIGNED,
    ROLE_DEASSIGNED,
    USER_LOGIN_ENABLED,
    USER_LOGIN_DISABLED,
    API_KEY_CREATED,
    API_KEY_REVOKED,
    ROLE_INHERITANCE_ADDED,
    ROLE_INHERITANCE_REMOVED,
    SOD_CONSTRAINT_CREATED,
    SOD_CONSTRAINT_UPDATED,
    SOD_CONSTRAINT_DELETED,
    USER_PASSWORD_CHANGED,
    USER_PASSWORD_RESET,
    USER_RENAMED,
    COMPETITOR_LINKED_TO_USER
}
