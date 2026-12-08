package com.arbitaja.backend.pam.core.application.permission;

import com.arbitaja.backend.pam.core.application.sod.SeparationOfDuties;
import com.arbitaja.backend.pam.core.port.out.permission.PermissionRepositoryPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Set;

/**
 * The keys a user holds in the current session (CheckAccess steps 2-5 with DSD): like
 * {@link EffectivePermissions}, but starting only from the session's active roles. Without
 * dynamic sets, or for an API key, every assigned role is active and the two give the same keys.
 * Administrative rules (escalation) use EffectivePermissions: they compare authorized roles.
 */
@Component
@RequiredArgsConstructor
public class SessionPermissions {

    private final EffectivePermissions effectivePermissions;
    private final PermissionRepositoryPort permissionRepository;
    private final SeparationOfDuties separationOfDuties;

    public Set<String> keysOf(@NonNull Integer userId, Integer competitionId) {
        Set<Integer> active = separationOfDuties.activeAssignedRoleIds(userId);
        if (active == null) {
            return effectivePermissions.keysOf(userId, competitionId);
        }
        return effectivePermissions.withoutConflicts(userId, competitionId,
            permissionRepository.findActivePermissionKeys(userId, competitionId, active));
    }
}
