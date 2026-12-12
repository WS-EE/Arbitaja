package com.arbitaja.backend.pam.core.application.permission;

import com.arbitaja.backend.pam.core.domain.enums.PermissionCode;
import com.arbitaja.backend.pam.core.port.in.permission.CheckAccessUseCase;
import com.arbitaja.backend.pam.core.port.out.user.UserRepositoryPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;

/**
 * CheckAccess: the effective permissions of the principal's roles in the scope must contain
 * every requested key.
 */
@Service
@RequiredArgsConstructor
public class CheckAccessService implements CheckAccessUseCase {

    private final UserRepositoryPort userRepositoryPort;
    private final SessionPermissions sessionPermissions;

    @Override
    public boolean checkAccess(@NonNull String username, @NonNull PermissionCode[] permissions, Integer competitionId) {
        Set<PermissionCode> effective = effectivePermissions(username, competitionId);
        return Arrays.stream(permissions).allMatch(effective::contains);
    }

    @Override
    public Set<PermissionCode> effectivePermissions(@NonNull String username, Integer competitionId) {
        return userRepositoryPort.findIdByUsername(username)
            .map(userId -> toCodes(sessionPermissions.keysOf(userId, competitionId)))
            .orElseGet(() -> EnumSet.noneOf(PermissionCode.class));
    }

    private static Set<PermissionCode> toCodes(Set<String> keys) {
        Set<PermissionCode> codes = EnumSet.noneOf(PermissionCode.class);
        for (PermissionCode code : PermissionCode.values()) {
            if (keys.contains(code.name())) {
                codes.add(code);
            }
        }
        return codes;
    }
}
