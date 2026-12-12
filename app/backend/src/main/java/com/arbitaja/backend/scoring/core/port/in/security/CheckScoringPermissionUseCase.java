package com.arbitaja.backend.scoring.core.port.in.security;

import com.arbitaja.backend.scoring.core.domain.enums.ScoringPermissionCode;
import lombok.NonNull;

/**
 * Input port for permission checks in the scoring context.
 */
public interface CheckScoringPermissionUseCase {

    /**
     * CheckAccess in PAM: whether the user holds every key, in the competition's scope
     * ({@code competitionId}, or {@code null} for global objects).
     */
    boolean assertUserHasPermissions(@NonNull String username, @NonNull ScoringPermissionCode[] permissions, Integer competitionId);
}
