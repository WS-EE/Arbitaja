package com.arbitaja.backend.competition.core.application.security;

import com.arbitaja.backend.competition.core.domain.enums.CompetitionPermissionCode;
import com.arbitaja.backend.competition.core.port.in.security.CheckCompetitionPermissionUseCase;
import com.arbitaja.backend.competition.core.port.out.security.CompetitionPermissionGatewayPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * Application service for permission checks in the competition context.
 */
@Service
@RequiredArgsConstructor
public class CheckCompetitionPermissionService implements CheckCompetitionPermissionUseCase {

    private final CompetitionPermissionGatewayPort permissionGateway;

    @Override
    public boolean assertUserHasPermissions(@NonNull String username, @NonNull CompetitionPermissionCode[] permissions, Integer competitionId) {
        return permissionGateway.userHasPermissions(username, permissions, competitionId);
    }
}

