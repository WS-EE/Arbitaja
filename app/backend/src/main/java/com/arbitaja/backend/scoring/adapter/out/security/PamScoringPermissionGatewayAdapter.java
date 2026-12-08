package com.arbitaja.backend.scoring.adapter.out.security;

import com.arbitaja.backend.pam.core.domain.enums.PermissionCode;
import com.arbitaja.backend.pam.core.port.in.permission.CheckAccessUseCase;
import com.arbitaja.backend.scoring.core.domain.enums.ScoringPermissionCode;
import com.arbitaja.backend.scoring.core.port.out.security.ScoringPermissionGatewayPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Arrays;

/**
 * Outbound adapter delegating scoring permission checks to PAM.
 */
@Component
@RequiredArgsConstructor
public class PamScoringPermissionGatewayAdapter implements ScoringPermissionGatewayPort {

    private final CheckAccessUseCase checkAccessUseCase;

    @Override
    public boolean userHasPermissions(@NonNull String username, @NonNull ScoringPermissionCode[] permissions, Integer competitionId) {
        PermissionCode[] pamPermissions = Arrays.stream(permissions)
            .map(permission -> PermissionCode.valueOf(permission.name()))
            .toArray(PermissionCode[]::new);
        return checkAccessUseCase.checkAccess(username, pamPermissions, competitionId);
    }
}
