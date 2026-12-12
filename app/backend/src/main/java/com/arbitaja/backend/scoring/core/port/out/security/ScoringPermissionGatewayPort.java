package com.arbitaja.backend.scoring.core.port.out.security;

import com.arbitaja.backend.scoring.core.domain.enums.ScoringPermissionCode;
import lombok.NonNull;

/**
 * Output port for delegating scoring permission checks to external systems.
 */
public interface ScoringPermissionGatewayPort {

    /**
     * Delegates to PAM's CheckAccess ({@code competitionId} {@code null} = global scope).
     */
    boolean userHasPermissions(@NonNull String username, @NonNull ScoringPermissionCode[] permissions, Integer competitionId);
}
