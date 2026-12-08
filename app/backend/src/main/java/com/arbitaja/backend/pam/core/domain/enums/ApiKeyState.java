package com.arbitaja.backend.pam.core.domain.enums;

/** A personal API key works only while it is ACTIVE: not revoked and not expired. */
public enum ApiKeyState {
    ACTIVE,
    EXPIRED,
    REVOKED
}
