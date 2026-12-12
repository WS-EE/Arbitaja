package com.arbitaja.backend.competition.core.port.out.security;

import com.arbitaja.backend.competition.core.domain.enums.CompetitionPermissionCode;
import lombok.NonNull;

/**
 * Output port for delegating competition permission checks to external systems.
 */
public interface CompetitionPermissionGatewayPort {

    /**
     * Delegates to PAM's CheckAccess ({@code competitionId} {@code null} = global scope).
     */
    boolean userHasPermissions(@NonNull String username, @NonNull CompetitionPermissionCode[] permissions, Integer competitionId);
}

