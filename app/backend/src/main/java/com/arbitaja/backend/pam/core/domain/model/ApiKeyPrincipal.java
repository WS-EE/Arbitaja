package com.arbitaja.backend.pam.core.domain.model;

/**
 * Who a valid personal API key acts as, and the competition it is limited to ({@code null}:
 * any competition its user may record in).
 */
public record ApiKeyPrincipal(Integer keyId, Integer userId, String username, Integer competitionId, ApiKeyKind kind) {
}
