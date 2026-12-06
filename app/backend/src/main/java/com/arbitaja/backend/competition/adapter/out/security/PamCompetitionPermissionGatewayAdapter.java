package com.arbitaja.backend.competition.adapter.out.security;

import com.arbitaja.backend.competition.core.domain.enums.CompetitionPermissionCode;
import com.arbitaja.backend.competition.core.port.out.security.CompetitionPermissionGatewayPort;
import com.arbitaja.backend.pam.core.domain.enums.PermissionCode;
import com.arbitaja.backend.pam.core.port.in.permission.CheckPermissionUseCase;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Arrays;

/**
 * Outbound adapter delegating competition permission checks to PAM.
 */
@Component
@RequiredArgsConstructor
public class PamCompetitionPermissionGatewayAdapter implements CompetitionPermissionGatewayPort {

    private final CheckPermissionUseCase checkPermissionUseCase;

    @Override
    public boolean userHasPermissions(@NonNull String username, @NonNull CompetitionPermissionCode[] permissions) {
        PermissionCode[] pamPermissions = Arrays.stream(permissions)
            .map(permission -> PermissionCode.valueOf(permission.name()))
            .toArray(PermissionCode[]::new);

        return checkPermissionUseCase.assertUserHasPermissions(username, pamPermissions);
    }
}

