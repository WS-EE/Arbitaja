package com.arbitaja.backend.pam.core.domain.model;

import com.arbitaja.backend.pam.core.domain.enums.ApiKeyState;
import lombok.Builder;
import lombok.Getter;

import java.time.Duration;
import java.time.Instant;

/**
 * A personal API key (spec 0005 phase 3). It records scores as its user, optionally only in
 * one competition. The secret itself is never stored: only its SHA-256 hash and its first
 * characters ({@code keyPrefix}) for lists.
 */
@Getter
@Builder(toBuilder = true)
public class ApiKey {

    private Integer id;
    private Integer userId;
    private String ownerUsername;
    private String name;
    private String keyPrefix;
    private Integer competitionId;
    /** {@code score} (personal) or {@code agent} (spec 0023). */
    @Builder.Default
    private ApiKeyKind kind = ApiKeyKind.SCORE;
    private String competitionName;
    private Integer createdByUserId;
    private String createdByUsername;
    private Instant createdAt;
    private Instant expiresAt;
    private Instant lastUsedAt;
    private Instant revokedAt;

    public ApiKeyState stateAt(Instant now) {
        if (revokedAt != null) {
            return ApiKeyState.REVOKED;
        }
        return expiresAt.isAfter(now) ? ApiKeyState.ACTIVE : ApiKeyState.EXPIRED;
    }

    /** Active, but expiring within the warning period. */
    public boolean expiresSoon(Instant now, int warningDays) {
        return stateAt(now) == ApiKeyState.ACTIVE && expiresAt.isBefore(now.plus(Duration.ofDays(warningDays)));
    }
}
