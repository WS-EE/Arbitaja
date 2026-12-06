package com.arbitaja.backend.competition.core.port.out.security;

import com.arbitaja.backend.competition.core.domain.enums.CompetitionPermissionCode;
import lombok.NonNull;

/**
 * Output port for delegating competition permission checks to external systems.
 */
public interface CompetitionPermissionGatewayPort {

    boolean userHasPermissions(@NonNull String username, @NonNull CompetitionPermissionCode[] permissions);
}

