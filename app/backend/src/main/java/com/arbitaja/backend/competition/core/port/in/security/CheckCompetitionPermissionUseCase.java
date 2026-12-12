package com.arbitaja.backend.competition.core.port.in.security;

import com.arbitaja.backend.competition.core.domain.enums.CompetitionPermissionCode;
import lombok.NonNull;

/**
 * Input port for permission checks in competition management.
 */
public interface CheckCompetitionPermissionUseCase {

    /**
     * CheckAccess in PAM: whether the user holds every key, in the competition's scope
     * ({@code competitionId}, or {@code null} for global objects).
     */
    boolean assertUserHasPermissions(@NonNull String username, @NonNull CompetitionPermissionCode[] permissions, Integer competitionId);
}

